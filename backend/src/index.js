import express from 'express';
import cors from 'cors';
import { PORT, UPLOAD_DIR } from './config.js';
import { db } from './db.js';
import authRouter from './routes/auth.js';
import productsRouter from './routes/products.js';
import favoritesRouter from './routes/favorites.js';
import ordersRouter from './routes/orders.js';
import systemRouter from './routes/system.js';

const app = express();
app.use(cors());
app.use(express.json({ limit: '1mb' }));

/* 静态图片：种子图片 + 用户上传的图片都从这里对外提供 */
app.use('/uploads', express.static(UPLOAD_DIR, { maxAge: '7d' }));

app.use('/api/auth', authRouter);
app.use('/api/products', productsRouter);
app.use('/api/favorites', favoritesRouter);
app.use('/api/orders', ordersRouter);
app.use('/api', systemRouter);

app.use((req, res) => res.status(404).json({ message: '接口不存在', path: req.path }));

// eslint-disable-next-line no-unused-vars
app.use((err, req, res, next) => {
  console.error('[error]', err);
  if (err?.code === 'LIMIT_FILE_SIZE') return res.status(400).json({ message: '单张图片不能超过 5MB' });
  if (err?.code === 'LIMIT_FILE_COUNT') return res.status(400).json({ message: '最多上传 6 张图片' });
  res.status(err.status || 500).json({ message: err.message || '服务器内部错误' });
});

app.listen(PORT, () => {
  const c = db.prepare('SELECT COUNT(*) AS c FROM products').get().c;
  console.log(`[shiguang-backend] http://127.0.0.1:${PORT}  已就绪，商品数: ${c}`);
});