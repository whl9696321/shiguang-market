import { Router } from 'express';
import { db } from '../db.js';
import { authRequired } from '../middleware/auth.js';

const router = Router();

router.get('/', authRequired, (req, res) => {
  const list = db
    .prepare(
      `SELECT p.id, p.title, p.price, p.original_price, p.cond, p.location, p.status, p.views, p.created_at,
              p.theme_color, u.nickname AS seller_nickname, c.name AS category_name,
              (SELECT url FROM product_images pi WHERE pi.product_id = p.id ORDER BY pi.sort, pi.id LIMIT 1) AS cover,
              (SELECT COUNT(*) FROM favorites f2 WHERE f2.product_id = p.id) AS favorite_count,
              f.created_at AS favorited_at
       FROM favorites f
       JOIN products p ON p.id = f.product_id
       JOIN users u ON u.id = p.user_id
       JOIN categories c ON c.id = p.category_id
       WHERE f.user_id = ?
       ORDER BY f.created_at DESC, p.id DESC`
    )
    .all(req.user.id);

  res.json({ list, total: list.length });
});

export default router;
