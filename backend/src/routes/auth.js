import { Router } from 'express';
import bcrypt from 'bcryptjs';
import jwt from 'jsonwebtoken';
import { db } from '../db.js';
import { JWT_SECRET } from '../config.js';
import { authRequired } from '../middleware/auth.js';

const router = Router();

/* 密码哈希成本因子（常量化，避免散落在代码里） */
const BCRYPT_COST = 10;
const PASSWORD_MIN = 6;
const PASSWORD_MAX = 72;
const NICKNAME_MAX = 24;
const CAMPUS_MAX = 24;
const BIO_MAX = 120;
const AVATAR_MAX = 200;

const publicUser = (u) => ({
  id: u.id,
  username: u.username,
  nickname: u.nickname,
  avatar: u.avatar,
  campus: u.campus,
  bio: u.bio,
  created_at: u.created_at
});

const sign = (u) => jwt.sign({ id: u.id, username: u.username }, JWT_SECRET, { expiresIn: '7d' });

/* 注册：查重 + 写入放进同一个事务，避免并发注册产生重复账号 */
router.post('/register', (req, res) => {
  const { username = '', password = '', nickname = '', campus = '' } = req.body || {};
  const name = String(username).trim();
  if (!/^[a-zA-Z0-9_]{3,20}$/.test(name)) return res.status(400).json({ message: '用户名需为 3-20 位字母、数字或下划线' });

  const pwd = String(password);
  if (pwd.length < PASSWORD_MIN) return res.status(400).json({ message: '密码至少 6 位' });
  if (pwd.length > PASSWORD_MAX) return res.status(400).json({ message: '密码不能超过 72 位' });

  const nickRaw = String(nickname).trim();
  const campRaw = String(campus).trim();
  if (nickRaw.length > NICKNAME_MAX) return res.status(400).json({ message: '昵称不能超过 24 个字' });
  if (campRaw.length > CAMPUS_MAX) return res.status(400).json({ message: '校区不能超过 24 个字' });
  const nick = nickRaw;
  const camp = campRaw;

  let info;
  try {
    info = db.transaction(() => {
      const exists = db.prepare('SELECT id FROM users WHERE username = ?').get(name);
      if (exists) return { duplicate: true };
      const hash = bcrypt.hashSync(pwd, BCRYPT_COST);
      return db
        .prepare('INSERT INTO users (username, password_hash, nickname, campus, bio) VALUES (?, ?, ?, ?, ?)')
        .run(name, hash, nick || name, camp || '东校区', '这个人很懒，还没写简介～');
    })();
  } catch (e) {
    // 唯一约束兜底：并发下仍可能撞名
    if (e?.code === 'SQLITE_CONSTRAINT_UNIQUE') return res.status(409).json({ message: '用户名已被注册' });
    console.error('[register] 写入失败:', e);
    return res.status(500).json({ message: '注册失败，请稍后再试' });
  }

  if (info?.duplicate) return res.status(409).json({ message: '用户名已被注册' });

  const user = db.prepare('SELECT * FROM users WHERE id = ?').get(info.lastInsertRowid);
  res.status(201).json({ token: sign(user), user: publicUser(user) });
});

router.post('/login', (req, res) => {
  const { username = '', password = '' } = req.body || {};
  const user = db.prepare('SELECT * FROM users WHERE username = ?').get(String(username).trim());
  if (!user || !bcrypt.compareSync(String(password), user.password_hash)) {
    return res.status(401).json({ message: '用户名或密码错误' });
  }
  res.json({ token: sign(user), user: publicUser(user) });
});

/* 我的信息：5 项统计合并为一条带子查询的 SQL，减少数据库往返 */
router.get('/me', authRequired, (req, res) => {
  const user = db.prepare('SELECT * FROM users WHERE id = ?').get(req.user.id);
  if (!user) return res.status(404).json({ message: '用户不存在' });

  const row = db
    .prepare(
      `SELECT
        (SELECT COUNT(*) FROM products WHERE user_id = ?) AS listed,
        (SELECT COUNT(*) FROM products WHERE user_id = ? AND status = 'on_sale') AS onSale,
        (SELECT COUNT(*) FROM orders WHERE buyer_id = ?) AS bought,
        (SELECT COUNT(*) FROM orders WHERE seller_id = ? AND status = 'completed') AS sold,
        (SELECT COUNT(*) FROM favorites WHERE user_id = ?) AS favorites`
    )
    .get(user.id, user.id, user.id, user.id, user.id);

  const stats = {
    listed: row.listed || 0,
    onSale: row.onSale || 0,
    bought: row.bought || 0,
    sold: row.sold || 0,
    favorites: row.favorites || 0
  };
  res.json({ user: publicUser(user), stats });
});

router.put('/me', authRequired, (req, res) => {
  const { nickname, campus, bio, avatar } = req.body || {};
  const cur = db.prepare('SELECT * FROM users WHERE id = ?').get(req.user.id);
  if (!cur) return res.status(404).json({ message: '用户不存在' });

  const nextNick = nickname === undefined ? cur.nickname : String(nickname).trim().slice(0, NICKNAME_MAX);
  const nextCamp = campus === undefined ? cur.campus : String(campus).trim().slice(0, CAMPUS_MAX);
  const nextBio = bio === undefined ? cur.bio : String(bio).trim().slice(0, BIO_MAX);
  const nextAvatar = avatar === undefined ? cur.avatar : String(avatar).slice(0, AVATAR_MAX);

  if (String(nickname ?? '').trim().length > NICKNAME_MAX) return res.status(400).json({ message: '昵称不能超过 24 个字' });
  if (String(campus ?? '').trim().length > CAMPUS_MAX) return res.status(400).json({ message: '校区不能超过 24 个字' });
  if (String(bio ?? '').trim().length > BIO_MAX) return res.status(400).json({ message: '简介不能超过 120 个字' });
  if (String(avatar ?? '').length > AVATAR_MAX) return res.status(400).json({ message: '头像地址不能超过 200 个字符' });

  db.prepare('UPDATE users SET nickname = ?, campus = ?, bio = ?, avatar = ? WHERE id = ?').run(
    nextNick || cur.nickname,
    nextCamp,
    nextBio,
    nextAvatar,
    req.user.id
  );
  res.json({ user: publicUser(db.prepare('SELECT * FROM users WHERE id = ?').get(req.user.id)) });
});

export default router;
