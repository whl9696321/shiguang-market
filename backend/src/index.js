import express from 'express';
import cors from 'cors';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { PORT, UPLOAD_DIR } from './config.js';
import { db, closeDb } from './db.js';
import authRouter from './routes/auth.js';
import productsRouter from './routes/products.js';
import favoritesRouter from './routes/favorites.js';
import ordersRouter from './routes/orders.js';
import systemRouter from './routes/system.js';

const __filename = fileURLToPath(import.meta.url);

const app = express();
app.use(cors());

/* 基础安全响应头（不加 CSP，避免影响前端静态资源与图片加载） */
app.use((req, res, next) => {
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('X-Frame-Options', 'SAMEORIGIN');
  res.setHeader('Referrer-Policy', 'strict-origin-when-cross-origin');
  next();
});

/* /api 响应不允许缓存，避免前端拿到过期的登录态与列表数据 */
app.use('/api', (req, res, next) => {
  res.setHeader('Cache-Control', 'no-store');
  next();
});

app.use(express.json({ limit: '1mb' }));

/* 静态图片：种子图片 + 用户上传的图片都从这里对外提供 */
app.use('/uploads', express.static(UPLOAD_DIR, { maxAge: '7d' }));

app.use('/api/auth', authRouter);
app.use('/api/products', productsRouter);
app.use('/api/favorites', favoritesRouter);
app.use('/api/orders', ordersRouter);
app.use('/api', systemRouter);

/* 404：统一 { message } 结构 */
app.use((req, res) => res.status(404).json({ message: '接口不存在', path: req.path }));

/* 统一错误处理：JSON 解析错误 / 上传限制 / 500 都返回 { message } */
// eslint-disable-next-line no-unused-vars
app.use((err, req, res, next) => {
  console.error('[error]', err);

  if (err?.type === 'entity.parse.failed' || err instanceof SyntaxError) {
    return res.status(400).json({ message: '请求参数格式不正确' });
  }
  if (err?.code === 'LIMIT_FILE_SIZE') return res.status(400).json({ message: '单张图片不能超过 5MB' });
  if (err?.code === 'LIMIT_FILE_COUNT') return res.status(400).json({ message: '最多上传 6 张图片' });

  const status = err.status || 500;
  const message = status < 500 ? err.message || '请求失败' : '服务器内部错误';
  res.status(status).json({ message });
});

let server = null;

/** 优雅退出：先停止接收新请求，再关闭数据库连接 */
function shutdown(signal) {
  console.log(`[shiguang-backend] 收到 ${signal}，正在优雅退出...`);
  const forceTimer = setTimeout(() => {
    console.warn('[shiguang-backend] 退出超时，强制结束');
    closeDb();
    process.exit(1);
  }, 5000);
  forceTimer.unref();

  const finish = () => {
    clearTimeout(forceTimer);
    closeDb();
    process.exit(0);
  };

  if (server) server.close(finish);
  else finish();
}

function start() {
  server = app.listen(PORT, () => {
    const c = db.prepare('SELECT COUNT(*) AS c FROM products').get().c;
    console.log(`[shiguang-backend] http://127.0.0.1:${PORT}  已就绪，商品数: ${c}`);
  });

  process.on('SIGINT', () => shutdown('SIGINT'));
  process.on('SIGTERM', () => shutdown('SIGTERM'));
}

/* 仅在直接执行 `node src/index.js` 时启动服务；被测试框架 import 时只导出 app */
const isDirectRun = process.argv[1] && path.resolve(process.argv[1]) === path.resolve(__filename);
if (isDirectRun) start();

export { app };
