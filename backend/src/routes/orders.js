import { Router } from 'express';
import { db } from '../db.js';
import { authRequired } from '../middleware/auth.js';

const router = Router();

const ORDER_SELECT = `
  SELECT o.id, o.product_id, o.buyer_id, o.seller_id, o.price, o.status, o.created_at, o.updated_at,
         p.title AS product_title, p.status AS product_status, p.theme_color,
         (SELECT url FROM product_images pi WHERE pi.product_id = p.id ORDER BY pi.sort, pi.id LIMIT 1) AS cover,
         ub.nickname AS buyer_nickname, us.nickname AS seller_nickname
  FROM orders o
  JOIN products p ON p.id = o.product_id
  JOIN users ub ON ub.id = o.buyer_id
  JOIN users us ON us.id = o.seller_id
`;

class HttpError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

/* 解析路径/请求体里的整型主键，非法时抛 400 */
function toIntId(value, label) {
  const n = Number(value);
  if (!Number.isFinite(n) || !Number.isInteger(n) || n <= 0) {
    throw new HttpError(400, `${label} 不合法`);
  }
  return n;
}

/* 下单事务：条件占位（on_sale → reserved），用 UPDATE 的 changes 防止并发超卖/重复下单 */
const createOrderTx = db.transaction((productId, userId) => {
  const p = db.prepare('SELECT * FROM products WHERE id = ?').get(productId);
  if (!p) throw new HttpError(404, '商品不存在');
  if (p.user_id === userId) throw new HttpError(400, '不能购买自己发布的商品');

  const lock = db.prepare("UPDATE products SET status = 'reserved' WHERE id = ? AND status = 'on_sale'").run(productId);
  if (lock.changes === 0) throw new HttpError(409, '手慢了，这件宝贝已经不在售了');

  const info = db
    .prepare('INSERT INTO orders (product_id, buyer_id, seller_id, price, status) VALUES (?, ?, ?, ?, ?)')
    .run(productId, userId, p.user_id, p.price, 'pending');
  return info.lastInsertRowid;
});

/* 确认收货 / 取消订单事务：订单与商品状态双重条件校验，避免状态不一致 */
const decideOrderTx = db.transaction((orderId, userId, action) => {
  const o = db.prepare('SELECT * FROM orders WHERE id = ?').get(orderId);
  if (!o) throw new HttpError(404, '订单不存在');
  if (o.buyer_id !== userId && o.seller_id !== userId) throw new HttpError(403, '无权操作该订单');
  if (o.status !== 'pending') throw new HttpError(409, '订单已结束，不能再操作');
  if (action === 'complete' && o.buyer_id !== userId) throw new HttpError(403, '只有买家可以确认收货');

  const prod = db.prepare('SELECT * FROM products WHERE id = ?').get(o.product_id);
  if (!prod) throw new HttpError(409, '关联商品不存在或已被删除');

  const productTarget = action === 'complete' ? 'sold' : 'on_sale';
  const lockP = db.prepare("UPDATE products SET status = ? WHERE id = ? AND status = 'reserved'").run(productTarget, o.product_id);
  if (lockP.changes === 0) throw new HttpError(409, '商品状态已变更，请刷新后重试');

  const orderTarget = action === 'complete' ? 'completed' : 'cancelled';
  const lockO = db.prepare("UPDATE orders SET status = ?, updated_at = datetime('now','localtime') WHERE id = ? AND status = 'pending'")
    .run(orderTarget, orderId);
  if (lockO.changes === 0) throw new HttpError(409, '订单状态已变更，请刷新后重试');

  return orderId;
});

/* 下单：创建订单并把商品置为 reserved（预留） */
router.post('/', authRequired, (req, res) => {
  let productId;
  try {
    productId = toIntId(req.body?.product_id, 'product_id');
  } catch (e) {
    return res.status(e.status || 400).json({ message: e.message });
  }
  try {
    const orderId = createOrderTx(productId, req.user.id);
    const order = db.prepare(`${ORDER_SELECT} WHERE o.id = ?`).get(orderId);
    res.status(201).json({ order });
  } catch (e) {
    res.status(e.status || 500).json({ message: e.message || '服务器内部错误' });
  }
});

/* 我的订单：role=buyer（我买到的） / seller（我卖出的） */
router.get('/', authRequired, (req, res) => {
  const role = req.query.role === 'seller' ? 'seller' : 'buyer';
  const col = role === 'seller' ? 'o.seller_id' : 'o.buyer_id';
  const list = db.prepare(`${ORDER_SELECT} WHERE ${col} = ? ORDER BY o.id DESC`).all(req.user.id);
  res.json({ list, role });
});

/* 确认收货 / 取消订单 */
router.patch('/:id', authRequired, (req, res) => {
  let id;
  try {
    id = toIntId(req.params.id, '订单 id');
  } catch (e) {
    return res.status(e.status || 400).json({ message: e.message });
  }
  const action = String(req.body?.action || '');
  if (action !== 'complete' && action !== 'cancel') {
    return res.status(400).json({ message: 'action 只能是 complete 或 cancel' });
  }
  try {
    decideOrderTx(id, req.user.id, action);
    res.json({ order: db.prepare(`${ORDER_SELECT} WHERE o.id = ?`).get(id) });
  } catch (e) {
    res.status(e.status || 500).json({ message: e.message || '服务器内部错误' });
  }
});

export default router;
