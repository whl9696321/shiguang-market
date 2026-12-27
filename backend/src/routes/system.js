import { Router } from 'express';
import fs from 'node:fs';
import { spawnSync } from 'node:child_process';
import { db } from '../db.js';
import { ASM_EXE, PY_URL, JAVA_URL } from '../config.js';

const router = Router();

const ASM_TIMEOUT_MS = 5000;
const MAX_PRICE_YUAN = 10_000_000;   // 价格上限：1000 万元
const MAX_COUNT = 1_000_000;         // credit 各计数上限
const MAX_CENTS = 4_294_967_295;     // uint32 上限，避免传给汇编程序时溢出

/* 调用汇编程序：参数以数组传递、不经 shell，带超时；统一返回 { data } 或 { status, message, raw? } */
function execAsm(args) {
  if (!fs.existsSync(ASM_EXE)) {
    return { status: 500, message: '汇编校验程序尚未编译，请先运行 asm/build.ps1' };
  }
  let out;
  try {
    out = spawnSync(ASM_EXE, args, { encoding: 'utf8', timeout: ASM_TIMEOUT_MS });
  } catch (err) {
    return { status: 500, message: '汇编校验程序执行异常', detail: String(err && err.message || err) };
  }
  if (out.error) return { status: 500, message: '汇编校验程序启动失败', detail: String(out.error) };
  if (out.status !== 0) {
    return { status: 500, message: '校验码程序执行失败', detail: String(out.stderr || '') };
  }
  const lastLine = String(out.stdout || '').trim().split(/\r?\n/).filter(Boolean).pop();
  let data;
  try {
    data = JSON.parse(lastLine);
  } catch {
    return { status: 500, message: '校验码输出解析失败', raw: String(out.stdout) };
  }
  return { data };
}

/* 解析 credit 计数：非负整数且不超过上限 */
function parseCount(value, label) {
  const n = Number(value);
  if (!Number.isFinite(n) || !Number.isInteger(n) || n < 0 || n > MAX_COUNT) {
    return { error: { status: 400, message: `${label} 需为 0 ~ ${MAX_COUNT} 的非负整数` } };
  }
  return { value: n };
}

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
  if (price > MAX_PRICE_YUAN) return res.status(400).json({ message: `price 不能超过 ${MAX_PRICE_YUAN} 元` });

  const cents = Math.round(price * 100);
  if (!Number.isSafeInteger(cents) || cents < 0 || cents > MAX_CENTS) {
    return res.status(400).json({ message: 'price 超出可计算范围' });
  }

  const r = execAsm([String(cents)]);
  if (r.status) return res.status(r.status).json({ message: r.message, ...(r.detail ? { detail: r.detail } : {}), ...(r.raw ? { raw: r.raw } : {}) });

  const { data } = r;
  if (!data || typeof data.code !== 'string') {
    return res.status(500).json({ message: '校验码输出解析失败', raw: String(data && JSON.stringify(data)) });
  }
  db.prepare('INSERT INTO verify_logs (price, code) VALUES (?, ?)').run(price, data.code);
  res.json({ ...data, price, engineLabel: 'x86-64 原生汇编 (asm/verify.exe)' });
});

/* 信用分（增量接口）：调用 verify.exe --credit <completed> <cancelled> <listed> */
router.get('/asm/credit', (req, res) => {
  const completed = parseCount(req.query.completed, 'completed');
  if (completed.error) return res.status(completed.error.status).json({ message: completed.error.message });
  const cancelled = parseCount(req.query.cancelled, 'cancelled');
  if (cancelled.error) return res.status(cancelled.error.status).json({ message: cancelled.error.message });
  const listed = parseCount(req.query.listed, 'listed');
  if (listed.error) return res.status(listed.error.status).json({ message: listed.error.message });

  const r = execAsm(['--credit', String(completed.value), String(cancelled.value), String(listed.value)]);
  if (r.status) return res.status(r.status).json({ message: r.message, ...(r.detail ? { detail: r.detail } : {}), ...(r.raw ? { raw: r.raw } : {}) });

  const { data } = r;
  const credit = Number(data && data.credit);
  if (!Number.isSafeInteger(credit) || credit < 0) {
    return res.status(500).json({ message: '信用分计算结果异常' });
  }
  res.json({
    engine: 'x86-64-asm',
    credit,
    completed: completed.value,
    cancelled: cancelled.value,
    listed: listed.value
  });
});

/* 看板数据：Node 本地统计 + Java 统计服务结果（Java 不可达时 java 为 null，不报错） */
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
