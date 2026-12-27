import { Router } from 'express';
import path from 'node:path';
import fs from 'node:fs';
import multer from 'multer';
import { db } from '../db.js';
import { UPLOAD_DIR, PY_URL } from '../config.js';
import { authRequired, authOptional } from '../middleware/auth.js';

const router = Router();

const MAX_PRICE = 1_000_000;
const MAX_KEYWORD_LEN = 50;
const STATUS_LIST = ['all', 'on_sale', 'reserved', 'sold'];

const upload = multer({
  storage: multer.diskStorage({
    destination: (req, file, cb) => cb(null, UPLOAD_DIR),
    filename: (req, file, cb) => {
      const ext = (path.extname(file.originalname) || '.jpg').toLowerCase();
      cb(null, `${Date.now()}-${Math.random().toString(36).slice(2, 8)}${ext}`);
    }
  }),
  limits: { fileSize: 5 * 1024 * 1024, files: 6 },
  fileFilter: (req, file, cb) => cb(null, /^image\//.test(file.mimetype))
});

const CARD_SELECT = `
  SELECT p.id, p.user_id, p.category_id, p.title, p.description, p.price, p.original_price,
         p.cond, p.location, p.theme_color, p.status, p.views, p.created_at,
         u.nickname AS seller_nickname, u.avatar AS seller_avatar, u.campus AS seller_campus,
         c.name AS category_name,
         (SELECT url FROM product_images pi WHERE pi.product_id = p.id ORDER BY pi.sort, pi.id LIMIT 1) AS cover,
         (SELECT COUNT(*) FROM favorites f WHERE f.product_id = p.id) AS favorite_count
  FROM products p
  JOIN users u ON u.id = p.user_id
  JOIN categories c ON c.id = p.category_id
`;

const SORTS = {
  new: 'p.created_at DESC, p.id DESC',
  hot: 'p.views DESC, p.id DESC',
  price_asc: 'p.price ASC, p.id DESC',
  price_desc: 'p.price DESC, p.id DESC'
};

/* LIKE 通配符转义：% _ \ 一律转义，配合 ESCAPE '\' 使用，避免关键词被当作通配符 */
function escapeLike(s) {
  return String(s).replace(/[\\%_]/g, (ch) => '\\' + ch);
}

function toInt(v, def) {
  const n = Number.parseInt(v, 10);
  return Number.isFinite(n) ? n : def;
}

function isValidId(id) {
  return Number.isInteger(id) && id > 0;
}

/* 仅删除 UPLOAD_DIR 下由 multer 生成的用户上传文件；绝不触碰 seed 种子图 */
function removeUploadedFile(filename) {
  if (!filename) return;
  const safe = path.basename(filename);
  if (!safe || safe === 'seed') return;
  const full = path.join(UPLOAD_DIR, safe);
  if (path.relative(UPLOAD_DIR, full).startsWith('..')) return;
  try { fs.rmSync(full, { force: true }); } catch { /* 忽略已删除/占用 */ }
}

/* 把数据库里的图片 url 解析为本地路径，保护 seed/ 种子图与越权路径 */
function urlsToLocalPaths(urls) {
  const out = [];
  for (const u of urls) {
    const m = String(u || '').match(/^\/uploads\/(.+)$/);
    if (!m) continue;
    const rel = m[1];
    if (rel === 'seed' || rel.startsWith('seed/')) continue;
    const full = path.join(UPLOAD_DIR, rel);
    if (path.relative(UPLOAD_DIR, full).startsWith('..')) continue;
    out.push(full);
  }
  return out;
}

async function detectThemeColor(fileUrl) {
  try {
    const rel = String(fileUrl || '').replace(/^\/?uploads\//, '');
    if (!rel) return '';
    const r = await fetch(`${PY_URL}/dominant-color?file=${encodeURIComponent(rel)}`, { signal: AbortSignal.timeout(2500) });
    if (!r.ok) return '';
    const data = await r.json();
    return data.hex || '';
  } catch {
    return '';
  }
}

/* 商品列表：关键词 / 分类 / 排序 / 分页 / 卖家过滤 */
router.get('/', authOptional, (req, res) => {
  const { keyword = '', category = '', sort = 'new', page = 1, pageSize = 12, seller = '', status = 'on_sale' } = req.query;

  const statusKey = String(status);
  if (!STATUS_LIST.includes(statusKey)) return res.status(400).json({ message: '状态筛选不合法' });

  let categoryId = null;
  if (String(category).trim() !== '') {
    categoryId = Number(category);
    if (!Number.isInteger(categoryId) || categoryId <= 0) return res.status(400).json({ message: '分类参数不合法' });
  }

  let pageN = toInt(page, 1);
  let sizeN = toInt(pageSize, 12);
  pageN = Math.max(1, pageN);
  sizeN = Math.min(50, Math.max(1, sizeN));

  const where = [];
  const params = [];

  if (statusKey !== 'all') {
    where.push('p.status = ?');
    params.push(statusKey);
  }
  if (seller === 'me') {
    if (!req.user) return res.status(401).json({ message: '请先登录' });
    where.push('p.user_id = ?');
    params.push(req.user.id);
  } else if (seller) {
    where.push('u.username = ?');
    params.push(String(seller));
  }
  if (categoryId !== null) {
    where.push('p.category_id = ?');
    params.push(categoryId);
  }
  const kw = String(keyword).trim().slice(0, MAX_KEYWORD_LEN);
  if (kw) {
    where.push('(p.title LIKE ? ESCAPE \'\\\' OR p.description LIKE ? ESCAPE \'\\\' )');
    const escaped = `%${escapeLike(kw)}%`;
    params.push(escaped, escaped);
  }

  const whereSql = where.length ? `WHERE ${where.join(' AND ')}` : '';
  const orderSql = SORTS[sort] || SORTS.new;

  const total = db.prepare(`SELECT COUNT(*) AS c FROM products p JOIN users u ON u.id = p.user_id ${whereSql}`).get(...params).c;
  const list = db
    .prepare(`${CARD_SELECT} ${whereSql} ORDER BY ${orderSql} LIMIT ? OFFSET ?`)
    .all(...params, sizeN, (pageN - 1) * sizeN);

  res.json({ list, total, page: pageN, pageSize: sizeN, totalPages: Math.ceil(total / sizeN) });
});

/* 商品详情（记录浏览历史、增加浏览量） */
router.get('/:id', authOptional, (req, res) => {
  const id = Number(req.params.id);
  if (!isValidId(id)) return res.status(400).json({ message: '商品 ID 不合法' });
  const p = db.prepare(`${CARD_SELECT} WHERE p.id = ?`).get(id);
  if (!p) return res.status(404).json({ message: '商品不存在或已下架' });

  const images = db.prepare('SELECT url FROM product_images WHERE product_id = ? ORDER BY sort, id').all(id).map((i) => i.url);
  const seller = db.prepare('SELECT id, username, nickname, avatar, campus, bio, created_at FROM users WHERE id = ?').get(p.user_id);
  /* 卖家在售/已售数量合并为一次聚合查询，减少数据库往返 */
  const sellerStats = db
    .prepare(
      `SELECT COALESCE(SUM(CASE WHEN status = 'on_sale' THEN 1 ELSE 0 END), 0) AS onSale,
              COALESCE(SUM(CASE WHEN status = 'sold' THEN 1 ELSE 0 END), 0) AS sold
       FROM products WHERE user_id = ?`
    )
    .get(p.user_id);

  db.prepare('UPDATE products SET views = views + 1 WHERE id = ?').run(id);
  if (req.user) db.prepare('INSERT INTO browse_logs (user_id, product_id) VALUES (?, ?)').run(req.user.id, id);

  const isFavorited = req.user
    ? !!db.prepare('SELECT 1 AS x FROM favorites WHERE user_id = ? AND product_id = ?').get(req.user.id, id)
    : false;

  res.json({ product: { ...p, views: p.views + 1, images }, seller, sellerStats, isFavorited });
});

/* 发布商品（multipart 上传多图）→ 顺带调用 Python 图像服务提取主色调 */
router.post('/', authRequired, upload.array('images', 6), async (req, res) => {
  const files = req.files || [];
  const cleanup = () => files.forEach((f) => removeUploadedFile(f.filename));

  const { title = '', description = '', price, original_price = 0, condition = '九成新', location = '', category_id } = req.body || {};
  const t = String(title).trim();
  const desc = String(description).trim().slice(0, 800);
  const cond = String(condition).trim().slice(0, 10);
  const loc = String(location).trim().slice(0, 20);

  if (t.length < 2 || t.length > 40) { cleanup(); return res.status(400).json({ message: '标题需为 2-40 个字' }); }
  if (desc.length > 800) { cleanup(); return res.status(400).json({ message: '描述不能超过 800 个字' }); }
  const priceN = Number(price);
  if (!Number.isFinite(priceN) || priceN <= 0 || priceN > MAX_PRICE) { cleanup(); return res.status(400).json({ message: '请输入正确的价格（0 - 1000000）' }); }
  const origN = Number(original_price);
  const orig = Number.isFinite(origN) && origN >= 0 && origN <= MAX_PRICE ? origN : 0;
  const catIdNum = Number(category_id);
  if (!Number.isInteger(catIdNum) || catIdNum <= 0) { cleanup(); return res.status(400).json({ message: '请选择分类' }); }
  const cat = db.prepare('SELECT id FROM categories WHERE id = ?').get(catIdNum);
  if (!cat) { cleanup(); return res.status(400).json({ message: '请选择分类' }); }
  if (!cond) { cleanup(); return res.status(400).json({ message: '请选择成色' }); }
  if (!files.length) { cleanup(); return res.status(400).json({ message: '至少上传一张商品图片' }); }

  let newId;
  try {
    newId = db.transaction(() => {
      const info = db
        .prepare('INSERT INTO products (user_id, category_id, title, description, price, original_price, cond, location) VALUES (?, ?, ?, ?, ?, ?, ?, ?)')
        .run(req.user.id, cat.id, t, desc, priceN, orig, cond, loc);
      const insImg = db.prepare('INSERT INTO product_images (product_id, url, sort) VALUES (?, ?, ?)');
      files.forEach((f, i) => insImg.run(info.lastInsertRowid, `/uploads/${f.filename}`, i));
      return Number(info.lastInsertRowid);
    })();
  } catch (e) {
    cleanup();
    console.error('[publish] 入库失败：', e);
    return res.status(500).json({ message: '发布失败，请稍后重试' });
  }

  const firstUrl = `/uploads/${files[0].filename}`;
  const themeColor = await detectThemeColor(firstUrl);
  if (themeColor) db.prepare('UPDATE products SET theme_color = ? WHERE id = ?').run(themeColor, newId);

  res.status(201).json({ id: newId, theme_color: themeColor });
});

router.patch('/:id/status', authRequired, (req, res) => {
  const id = Number(req.params.id);
  if (!isValidId(id)) return res.status(400).json({ message: '商品 ID 不合法' });
  const { status } = req.body || {};
  if (!['on_sale', 'sold'].includes(status)) return res.status(400).json({ message: '状态不合法' });
  const p = db.prepare('SELECT * FROM products WHERE id = ?').get(id);
  if (!p) return res.status(404).json({ message: '商品不存在' });
  if (p.user_id !== req.user.id) return res.status(403).json({ message: '只能操作自己发布的商品' });
  db.prepare('UPDATE products SET status = ? WHERE id = ?').run(status, id);
  res.json({ id, status });
});

router.delete('/:id', authRequired, (req, res) => {
  const id = Number(req.params.id);
  if (!isValidId(id)) return res.status(400).json({ message: '商品 ID 不合法' });
  const p = db.prepare('SELECT * FROM products WHERE id = ?').get(id);
  if (!p) return res.status(404).json({ message: '商品不存在' });
  if (p.user_id !== req.user.id) return res.status(403).json({ message: '只能删除自己发布的商品' });

  /* 存在 pending（待确认）订单时拒绝删除；completed / cancelled 订单记录保留 */
  const pending = db.prepare("SELECT COUNT(*) AS c FROM orders WHERE product_id = ? AND status = 'pending'").get(id).c;
  if (pending > 0) return res.status(409).json({ message: '该商品还有待确认的订单，暂时不能删除，请先完成或取消订单' });

  const imgs = db.prepare('SELECT url FROM product_images WHERE product_id = ?').all(id).map((r) => r.url);

  db.transaction(() => {
    db.prepare('DELETE FROM product_images WHERE product_id = ?').run(id);
    db.prepare('DELETE FROM messages WHERE product_id = ?').run(id);
    db.prepare('DELETE FROM favorites WHERE product_id = ?').run(id);
    db.prepare('DELETE FROM browse_logs WHERE product_id = ?').run(id);
    db.prepare('DELETE FROM products WHERE id = ?').run(id);
  })();

  /* 事务提交后再清理本地用户上传文件；seed 种子图与其它商品文件受保护 */
  for (const full of urlsToLocalPaths(imgs)) {
    try { fs.rmSync(full, { force: true }); } catch { /* 忽略占用 */ }
  }

  res.json({ ok: true });
});

/* 收藏切换 */
router.post('/:id/favorite', authRequired, (req, res) => {
  const id = Number(req.params.id);
  if (!isValidId(id)) return res.status(400).json({ message: '商品 ID 不合法' });
  const p = db.prepare('SELECT id FROM products WHERE id = ?').get(id);
  if (!p) return res.status(404).json({ message: '商品不存在' });
  const exists = db.prepare('SELECT 1 AS x FROM favorites WHERE user_id = ? AND product_id = ?').get(req.user.id, id);
  if (exists) {
    db.prepare('DELETE FROM favorites WHERE user_id = ? AND product_id = ?').run(req.user.id, id);
    return res.json({ favorited: false });
  }
  db.prepare('INSERT INTO favorites (user_id, product_id) VALUES (?, ?)').run(req.user.id, id);
  res.json({ favorited: true });
});

/* 留言 */
router.get('/:id/messages', (req, res) => {
  const id = Number(req.params.id);
  if (!isValidId(id)) return res.status(400).json({ message: '商品 ID 不合法' });
  const list = db
    .prepare(
      `SELECT m.id, m.content, m.created_at, u.nickname, u.avatar, u.id AS user_id
       FROM messages m JOIN users u ON u.id = m.user_id
       WHERE m.product_id = ? ORDER BY m.id ASC`
    )
    .all(id);
  res.json({ list });
});

router.post('/:id/messages', authRequired, (req, res) => {
  const id = Number(req.params.id);
  if (!isValidId(id)) return res.status(400).json({ message: '商品 ID 不合法' });
  const content = String(req.body?.content || '').trim();
  if (!content || content.length > 300) return res.status(400).json({ message: '留言需为 1-300 个字' });
  const p = db.prepare('SELECT id FROM products WHERE id = ?').get(id);
  if (!p) return res.status(404).json({ message: '商品不存在' });
  const info = db.prepare('INSERT INTO messages (product_id, user_id, content) VALUES (?, ?, ?)').run(id, req.user.id, content);
  const msg = db
    .prepare('SELECT m.id, m.content, m.created_at, u.nickname, u.avatar, u.id AS user_id FROM messages m JOIN users u ON u.id = m.user_id WHERE m.id = ?')
    .get(info.lastInsertRowid);
  res.status(201).json({ message: msg });
});

/* 相似推荐：调用 Python 推荐服务，挂了就用 SQL 兜底 */
router.get('/:id/similar', authOptional, async (req, res) => {
  const id = Number(req.params.id);
  if (!isValidId(id)) return res.status(400).json({ message: '商品 ID 不合法' });
  const p = db.prepare('SELECT * FROM products WHERE id = ?').get(id);
  if (!p) return res.status(404).json({ message: '商品不存在' });

  try {
    const u = new URL(`${PY_URL}/recommend`);
    u.searchParams.set('product_id', String(id));
    if (req.user) u.searchParams.set('user_id', String(req.user.id));
    u.searchParams.set('limit', '6');
    const r = await fetch(u, { signal: AbortSignal.timeout(4000) });
    if (r.ok) {
      const list = await r.json();
      return res.json({ source: 'python-recommend', list });
    }
  } catch {
    /* Python 服务不可用 → 走 SQL 兜底 */
  }

  const list = db
    .prepare(`${CARD_SELECT} WHERE p.status = 'on_sale' AND p.id <> ? AND p.category_id = ? ORDER BY p.views DESC LIMIT 6`)
    .all(id, p.category_id);
  res.json({ source: 'sql-fallback', list });
});

export default router;
