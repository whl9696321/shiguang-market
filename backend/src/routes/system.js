import { Router } from 'express';
import fs from 'node:fs';
import { spawnSync } from 'node:child_process';
import { db } from '../db.js';
import { ASM_EXE, PY_URL, JAVA_URL } from '../config.js';

const router = Router();

/* 健康检查 */
router.get('/health', (req, res) => {
  res.json({ ok: true, service: 'shiguang-node-backend', time: new Date().toISOString() });
});

/* 分类列表 */
router.get('/categories', (req, res) => {
  const list = db.prepare('SELECT * FROM categories ORDER BY sort, id').all();
  res.json({ list });
});

/* 三个辅助服务的在线状态（看板顶部展示） */
router.get('/services/status', async (req, res) => {
  const ping = async (url) => {
    try {
      const r = await fetch(url, { signal: AbortSignal.timeout(1500) });
      return r.ok;
    } catch {
      return false;
    }
  };
  const [py, java] = await Promise.all([ping(`${PY_URL}/health`), ping(`${JAVA_URL}/health`)]);
  res.json({
    node: 'online',
    python: py ? 'online' : 'offline',
    java: java ? 'online' : 'offline',
    asm: fs.existsSync(ASM_EXE) ? 'ready' : 'missing'
  });
});

/* x86-64 汇编校验码：调用 asm/verify.exe（64 位原生汇编实现） */
router.get('/asm/verify', (req, res) => {
  const price = Number(req.query.price);
  if (!Number.isFinite(price) || price <= 0) return res.status(400).json({ message: 'price 不合法' });
  if (!fs.existsSync(ASM_EXE)) return res.status(500).json({ message: '汇编校验程序尚未编译，请先运行 asm/build.ps1' });

  const cents = Math.round(price * 100);
  const out = spawnSync(ASM_EXE, [String(cents)], { encoding: 'utf8', timeout: 2000 });
  if (out.status !== 0) return res.status(500).json({ message: '校验码程序执行失败', detail: out.stderr || String(out.error || '') });

  try {
    const data = JSON.parse(String(out.stdout).trim().split(/\r?\n/).pop());
    db.prepare('INSERT INTO verify_logs (price, code) VALUES (?, ?)').run(price, data.code);
    res.json({ ...data, price, engineLabel: 'x86-64 原生汇编 (asm/verify.exe)' });
  } catch {
    res.status(500).json({ message: '校验码输出解析失败', raw: String(out.stdout) });
  }
});

/* 看板数据：Node 本地统计 + Java 统计服务结果 */
router.get('/dashboard/overview', async (req, res) => {
  const one = (sql, ...args) => db.prepare(sql).get(...args);
  const local = {
    users: one('SELECT COUNT(*) AS c FROM users').c,
    products: one('SELECT COUNT(*) AS c FROM products').c,
    onSale: one("SELECT COUNT(*) AS c FROM products WHERE status = 'on_sale'").c,
    orders: one('SELECT COUNT(*) AS c FROM orders').c,
    completedOrders: one("SELECT COUNT(*) AS c FROM orders WHERE status = 'completed'").c,
    gmv: one("SELECT COALESCE(SUM(price), 0) AS s FROM orders WHERE status = 'completed'").s,
    favorites: one('SELECT COUNT(*) AS c FROM favorites').c,
    messages: one('SELECT COUNT(*) AS c FROM messages').c,
    verifyCalls: one('SELECT COUNT(*) AS c FROM verify_logs').c
  };

  let java = null;
  try {
    const r = await fetch(`${JAVA_URL}/stats/overview`, { signal: AbortSignal.timeout(2500) });
    if (r.ok) java = await r.json();
  } catch {
    java = null;
  }

  res.json({ local, java, generatedAt: new Date().toLocaleString('zh-CN') });
});

export default router;