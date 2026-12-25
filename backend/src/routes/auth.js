import { Router } from 'express';
import bcrypt from 'bcryptjs';
import jwt from 'jsonwebtoken';
import { db } from '../db.js';
import { JWT_SECRET } from '../config.js';
import { authRequired } from '../middleware/auth.js';

const router = Router();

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

router.post('/register', (req, res) => {
  const { username = '', password = '', nickname = '', campus = '' } = req.body || {};
  const name = String(username).trim();
  if (!/^[a-zA-Z0-9_]{3,20}$/.test(name)) return res.status(400).json({ message: '用户名需为 3-20 位字母、数字或下划线' });
  if (String(password).length < 6) return res.status(400).json({ message: '密码至少 6 位' });

  const exists = db.prepare('SELECT id FROM users WHERE username = ?').get(name);
  if (exists) return res.status(409).json({ message: '用户名已被注册' });

  const hash = bcrypt.hashSync(String(password), 8);
  const info = db
    .prepare('INSERT INTO users (username, password_hash, nickname, campus, bio) VALUES (?, ?, ?, ?, ?)')
    .run(name, hash, String(nickname).trim() || name, String(campus).trim() || '东校区', '这个人很懒，还没写简介～');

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

router.get('/me', authRequired, (req, res) => {
  const user = db.prepare('SELECT * FROM users WHERE id = ?').get(req.user.id);
  if (!user) return res.status(404).json({ message: '用户不存在' });
  const stats = {
    listed: db.prepare('SELECT COUNT(*) AS c FROM products WHERE user_id = ?').get(user.id).c,
    onSale: db.prepare("SELECT COUNT(*) AS c FROM products WHERE user_id = ? AND status = 'on_sale'").get(user.id).c,
    bought: db.prepare('SELECT COUNT(*) AS c FROM orders WHERE buyer_id = ?').get(user.id).c,
    sold: db.prepare("SELECT COUNT(*) AS c FROM orders WHERE seller_id = ? AND status = 'completed'").get(user.id).c,
    favorites: db.prepare('SELECT COUNT(*) AS c FROM favorites WHERE user_id = ?').get(user.id).c
  };
  res.json({ user: publicUser(user), stats });
});

router.put('/me', authRequired, (req, res) => {
  const { nickname, campus, bio, avatar } = req.body || {};
  const cur = db.prepare('SELECT * FROM users WHERE id = ?').get(req.user.id);
  if (!cur) return res.status(404).json({ message: '用户不存在' });
  db.prepare('UPDATE users SET nickname = ?, campus = ?, bio = ?, avatar = ? WHERE id = ?').run(
    String(nickname ?? cur.nickname).trim().slice(0, 24) || cur.nickname,
    String(campus ?? cur.campus).trim().slice(0, 24),
    String(bio ?? cur.bio).trim().slice(0, 120),
    String(avatar ?? cur.avatar).slice(0, 200),
    req.user.id
  );
  res.json({ user: publicUser(db.prepare('SELECT * FROM users WHERE id = ?').get(req.user.id)) });
});

export default router;