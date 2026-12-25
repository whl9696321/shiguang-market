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

/* 下单：创建订单并把商品置为 reserved（预留） */
router.post('/', authRequired, (req, res) => {
  const productId = Number(req.body?.product_id);
  const p = db.prepare('SELECT * FROM products WHERE id = ?').get(productId);
  if (!p) return res.status(404).json({ message: '商品不存在' });
  if (p.user_id === req.user.id) return res.status(400).json({ message: '不能购买自己发布的商品' });
  if (p.status !== 'on_sale') return res.status(409).json({ message: '手慢了，这件宝贝已经不在售了' });

  const info = db.prepare('INSERT INTO orders (product_id, buyer_id, seller_id, price, status) VALUES (?, ?, ?, ?, ?)').run(productId, req.user.id, p.user_id, p.price, 'pending');
  db.prepare("UPDATE products SET status = 'reserved' WHERE id = ?").run(productId);
  const order = db.prepare(`${ORDER_SELECT} WHERE o.id = ?`).get(info.lastInsertRowid);
  res.status(201).json({ order });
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
  const id = Number(req.params.id);
  const action = req.body?.action;
  const o = db.prepare('SELECT * FROM orders WHERE id = ?').get(id);
  if (!o) return res.status(404).json({ message: '订单不存在' });
  if (o.buyer_id !== req.user.id && o.seller_id !== req.user.id) return res.status(403).json({ message: '无权操作该订单' });
  if (o.status !== 'pending') return res.status(409).json({ message: '订单已结束，不能再操作' });

  if (action === 'complete') {
    if (o.buyer_id !== req.user.id) return res.status(403).json({ message: '只有买家可以确认收货' });
    db.prepare("UPDATE orders SET status = 'completed', updated_at = datetime('now','localtime') WHERE id = ?").run(id);
    db.prepare("UPDATE products SET status = 'sold' WHERE id = ?").run(o.product_id);
  } else if (action === 'cancel') {
    db.prepare("UPDATE orders SET status = 'cancelled', updated_at = datetime('now','localtime') WHERE id = ?").run(id);
    db.prepare("UPDATE products SET status = 'on_sale' WHERE id = ?").run(o.product_id);
  } else {
    return res.status(400).json({ message: 'action 只能是 complete 或 cancel' });
  }
  res.json({ order: db.prepare(`${ORDER_SELECT} WHERE o.id = ?`).get(id) });
});

export default router;