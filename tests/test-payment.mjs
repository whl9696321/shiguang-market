/**
 * 拾光集市 · 微信 / 支付宝扫码支付专项测试（纯 Node 22+，无第三方依赖）
 *
 * 运行：
 *   BASE_URL=http://127.0.0.1:3199 node tests/test-payment.mjs
 *
 * 注意：run-all.ps1 以 -Dsg.paymentTtl=2 启动主后端（支付 TTL 仅 2 秒），
 * 用例 e 会等待约 3.2 秒让待支付订单自然过期；本地默认 300 秒 TTL 下不要直接跑本文件的过期用例。
 *
 * 覆盖（对照 docs/java-backend-contract.md §2/§3）：
 *   a) wechat / alipay 下单：provider/provider_name/amount/qr_content/二维码 data URL/expires_at/商品 reserved
 *   b) GET /api/payments/{token} 公开可读，含 notice/simulated/remaining_seconds
 *   c) mock-pay 后支付 paid、订单 pending；重复 mock-pay 幂等 alreadyPaid=true
 *   d) 取消待支付订单：payment_status=closed、商品恢复 on_sale；已支付订单取消后释放商品
 *   e) TTL 过期：支付 expired、订单 cancelled、商品 on_sale；过期后再 mock-pay 返回 409
 *   f) 非法 pay_method 返回 400
 *   g) 并发/重复下单同一商品：第二个请求 409
 *
 * 每个用例打印 PASS/FAIL；任一失败进程退出码为 1。
 */

const BASE_URL = (process.env.BASE_URL || 'http://127.0.0.1:3000').replace(/\/+$/, '');

let pass = 0;
let fail = 0;
const failures = [];

function check(name, cond, detail = '') {
  if (cond) {
    pass += 1;
    console.log(`PASS  ${name}`);
  } else {
    fail += 1;
    failures.push(name);
    console.log(`FAIL  ${name}${detail ? `  —— ${detail}` : ''}`);
  }
}

async function req(method, path, { token, body } = {}) {
  const headers = {};
  if (token) headers.Authorization = `Bearer ${token}`;
  let payload;
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
    payload = JSON.stringify(body);
  }
  const res = await fetch(BASE_URL + path, { method, headers, body: payload });
  let json = null;
  try {
    json = await res.json();
  } catch {
    /* 非 JSON 响应 */
  }
  return { status: res.status, json };
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

/** 解析二维码 data URL，返回 Buffer；非法返回 null。 */
function decodeQrDataUrl(dataUrl) {
  const prefix = 'data:image/png;base64,';
  if (typeof dataUrl !== 'string' || !dataUrl.startsWith(prefix)) return null;
  const b64 = dataUrl.slice(prefix.length);
  if (!/^[A-Za-z0-9+/=]+$/.test(b60fix(b64))) return null;
  try {
    return Buffer.from(b64, 'base64');
  } catch {
    return null;
  }
}

// 兼容正则：去掉可能的空白后再校验
function b60fix(s) {
  return s.replace(/\s+/g, '');
}

function isPng(buf) {
  return Buffer.isBuffer(buf) && buf.length > 100
    && buf[0] === 137 && buf[1] === 80 && buf[2] === 78 && buf[3] === 71;
}

/** 取 n 个不属于当前登录用户的在售商品（带详情校验卖家）。 */
async function pickProducts(token, meUsername, n) {
  const listRes = await req('GET', '/api/products?pageSize=50', { token });
  const list = listRes.json?.list || [];
  const picked = [];
  for (const item of list) {
    if (picked.length >= n) break;
    const detail = await req('GET', `/api/products/${item.id}`);
    const p = detail.json?.product;
    const seller = detail.json?.seller;
    if (!p) continue;
    if (p.status !== 'on_sale') continue;
    if (seller?.username && seller.username === meUsername) continue;
    picked.push({ id: p.id, price: Number(p.price), title: p.title });
  }
  return picked;
}

async function placeOrder(token, productId, payMethod) {
  const body = { product_id: productId };
  if (payMethod !== undefined) body.pay_method = payMethod;
  return req('POST', '/api/orders', { token, body });
}

async function main() {
  console.log(`[test-payment] BASE_URL = ${BASE_URL}`);

  /* ---------- 0. 登录演示账号 ---------- */
  const login = await req('POST', '/api/auth/login', { body: { username: 'demo', password: '123456' } });
  const token = login.json?.token;
  check('POST /api/auth/login 200 并返回 token', login.status === 200 && typeof token === 'string' && token.length > 0,
    `status=${login.status}`);
  if (!token) {
    console.log('\n[test-payment] 无可用登录凭据，后续用例无法执行。');
    console.log(`\n[test-payment] 合计 PASS=${pass}  FAIL=${fail}  总用例=${pass + fail}`);
    process.exit(1);
  }

  const me = await req('GET', '/api/auth/me', { token });
  const meUsername = me.json?.user?.username || 'demo';
  check('GET /api/auth/me 返回当前用户', me.status === 200 && typeof meUsername === 'string', `status=${me.status}`);

  const products = await pickProducts(token, meUsername, 4);
  check('存在 ≥4 个他人在售商品可供支付测试', products.length >= 4, `实际 ${products.length} 个`);
  if (products.length < 4) {
    console.log('\n[test-payment] 测试商品不足，后续用例无法执行。');
    console.log(`\n[test-payment] 合计 PASS=${pass}  FAIL=${fail}  总用例=${pass + fail}`);
    process.exit(1);
  }
  const [p1, p2, p3, p4] = products;

  /* ---------- a) 微信 / 支付宝下单 ---------- */
  console.log('\n-- a) 下单：wechat / alipay --');
  const orderWechat = await placeOrder(token, p1.id, 'wechat');
  check('微信下单 POST /api/orders 201', orderWechat.status === 201, `status=${orderWechat.status}`);
  const orderW = orderWechat.json?.order;
  const payW = orderWechat.json?.payment;
  check('微信订单 status=pending_payment', orderW?.status === 'pending_payment', `status=${orderW?.status}`);
  check('微信 payment.provider=wechat', payW?.provider === 'wechat', `provider=${payW?.provider}`);
  check('微信 provider_name=微信支付', payW?.provider_name === '微信支付', `provider_name=${payW?.provider_name}`);
  check('微信 amount=商品价格', Number(payW?.amount) === p1.price, `amount=${payW?.amount} price=${p1.price}`);
  check('微信 qr_content 包含 /pay/', typeof payW?.qr_content === 'string' && payW.qr_content.includes('/pay/'),
    `qr_content=${payW?.qr_content}`);
  const qrW = decodeQrDataUrl(payW?.qr_data_url);
  check('微信二维码 data URL 可解析为 PNG', isPng(qrW), `bytes=${qrW ? qrW.length : 0}`);
  check('微信 expires_at 为未来时间', Number(payW?.expires_at) > Date.now(), `expires_at=${payW?.expires_at}`);
  check('微信订单关联商品 reserved', orderW?.product_status === 'reserved', `product_status=${orderW?.product_status}`);

  const orderAlipay = await placeOrder(token, p2.id, 'alipay');
  check('支付宝下单 POST /api/orders 201', orderAlipay.status === 201, `status=${orderAlipay.status}`);
  const orderA = orderAlipay.json?.order;
  const payA = orderAlipay.json?.payment;
  check('支付宝订单 status=pending_payment', orderA?.status === 'pending_payment', `status=${orderA?.status}`);
  check('支付宝 payment.provider=alipay', payA?.provider === 'alipay', `provider=${payA?.provider}`);
  check('支付宝 provider_name=支付宝', payA?.provider_name === '支付宝', `provider_name=${payA?.provider_name}`);
  check('支付宝 amount=商品价格', Number(payA?.amount) === p2.price, `amount=${payA?.amount} price=${p2.price}`);
  check('支付宝 qr_content 包含 /pay/', typeof payA?.qr_content === 'string' && payA.qr_content.includes('/pay/'),
    `qr_content=${payA?.qr_content}`);
  const qrA = decodeQrDataUrl(payA?.qr_data_url);
  check('支付宝二维码 data URL 可解析为 PNG', isPng(qrA), `bytes=${qrA ? qrA.length : 0}`);
  check('支付宝 expires_at 为未来时间', Number(payA?.expires_at) > Date.now(), `expires_at=${payA?.expires_at}`);
  check('支付宝订单关联商品 reserved', orderA?.product_status === 'reserved', `product_status=${orderA?.product_status}`);
  // 支付宝单留到用例 d：待支付状态下取消，校验支付流水置 closed

  /* ---------- b) 公开查询支付详情 ---------- */
  console.log('\n-- b) GET /api/payments/{token} 公开可读 --');
  const pub = await req('GET', `/api/payments/${payW?.qr_token}`);
  check('公开查询支付 200（无需登录）', pub.status === 200, `status=${pub.status}`);
  const pubPay = pub.json?.payment;
  const pubOrder = pub.json?.order;
  check('支付对象含 simulated=true', pubPay?.simulated === true, `simulated=${pubPay?.simulated}`);
  check('支付对象含演示 notice 文案', typeof pubPay?.notice === 'string' && pubPay.notice.length > 0,
    `notice=${pubPay?.notice}`);
  check('pending 支付 remaining_seconds 为非负整数', Number.isInteger(pubPay?.remaining_seconds) && pubPay.remaining_seconds >= 0,
    `remaining_seconds=${pubPay?.remaining_seconds}`);
  check('返回体含 order 订单对象', typeof pubOrder === 'object' && pubOrder !== null);
  check('返回体含 product 商品对象', typeof pub.json?.product === 'object' && pub.json.product !== null);
  check('返回体含 seller 卖家对象', typeof pub.json?.seller === 'object' && pub.json.seller !== null);

  /* ---------- c) mock-pay 支付成功 + 幂等 ---------- */
  console.log('\n-- c) mock-pay 支付成功与重复支付幂等 --');
  const payRes = await req('POST', `/api/payments/${payW?.qr_token}/mock-pay`);
  check('mock-pay 200', payRes.status === 200, `status=${payRes.status}`);
  check('支付后 payment.status=paid', payRes.json?.payment?.status === 'paid', `status=${payRes.json?.payment?.status}`);
  check('支付后订单 status=pending（待收货）', payRes.json?.order?.status === 'pending', `status=${payRes.json?.order?.status}`);
  check('首次 mock-pay alreadyPaid=false', payRes.json?.alreadyPaid === false, `alreadyPaid=${payRes.json?.alreadyPaid}`);

  const payAgain = await req('POST', `/api/payments/${payW?.qr_token}/mock-pay`);
  check('重复 mock-pay 仍 200', payAgain.status === 200, `status=${payAgain.status}`);
  check('重复 mock-pay 幂等 alreadyPaid=true', payAgain.json?.alreadyPaid === true, `alreadyPaid=${payAgain.json?.alreadyPaid}`);
  check('重复支付后 payment.status 仍为 paid', payAgain.json?.payment?.status === 'paid',
    `status=${payAgain.json?.payment?.status}`);

  /* ---------- d) 取消待支付订单：payment_status=closed，商品恢复在售 ---------- */
  console.log('\n-- d) 取消待支付（pending_payment）订单 --');
  const cancelUnpaid = await req('PATCH', `/api/orders/${orderA.id}`, { token, body: { action: 'cancel' } });
  check('取消待支付订单 200', cancelUnpaid.status === 200, `status=${cancelUnpaid.status}`);
  check('取消后 payment_status=closed', cancelUnpaid.json?.order?.payment_status === 'closed',
    `payment_status=${cancelUnpaid.json?.order?.payment_status}`);
  const afterCancelA = await req('GET', `/api/products/${p2.id}`);
  check('取消后商品恢复 on_sale', afterCancelA.json?.product?.status === 'on_sale',
    `status=${afterCancelA.json?.product?.status}`);

  // 已支付待收货订单也允许取消：订单 cancelled、商品释放回 on_sale（契约只要求 pending 流水 -> closed）
  const cancelPaid = await req('PATCH', `/api/orders/${orderW.id}`, { token, body: { action: 'cancel' } });
  check('取消已支付待收货订单 200', cancelPaid.status === 200, `status=${cancelPaid.status}`);
  check('已支付订单取消后 order.status=cancelled', cancelPaid.json?.order?.status === 'cancelled',
    `status=${cancelPaid.json?.order?.status}`);
  const afterCancelW = await req('GET', `/api/products/${p1.id}`);
  check('已支付订单取消后商品恢复 on_sale', afterCancelW.json?.product?.status === 'on_sale',
    `status=${afterCancelW.json?.product?.status}`);

  /* ---------- e) TTL 过期：expired / cancelled / on_sale，再支付 409 ---------- */
  console.log('\n-- e) 订单超时过期（TTL=2s，等待约 3.2s） --');
  const expireOrder = await placeOrder(token, p3.id, 'alipay');
  check('过期用例：新建待支付订单 201', expireOrder.status === 201, `status=${expireOrder.status}`);
  const expPay = expireOrder.json?.payment;
  const expOrder = expireOrder.json?.order;
  check('过期用例：初始 pending_payment', expOrder?.status === 'pending_payment', `status=${expOrder?.status}`);

  await sleep(3200);

  const expPub = await req('GET', `/api/payments/${expPay?.qr_token}`);
  check('过期后查询支付 200', expPub.status === 200, `status=${expPub.status}`);
  check('过期后 payment.status=expired', expPub.json?.payment?.status === 'expired',
    `status=${expPub.json?.payment?.status}`);
  check('过期后订单 status=cancelled', expPub.json?.order?.status === 'cancelled',
    `status=${expPub.json?.order?.status}`);
  const afterExpire = await req('GET', `/api/products/${p3.id}`);
  check('过期后商品恢复 on_sale', afterExpire.json?.product?.status === 'on_sale',
    `status=${afterExpire.json?.product?.status}`);

  const expPayAgain = await req('POST', `/api/payments/${expPay?.qr_token}/mock-pay`);
  check('过期后再 mock-pay 返回 409', expPayAgain.status === 409, `status=${expPayAgain.status}`);

  /* ---------- f) 非法支付方式 400 ---------- */
  console.log('\n-- f) 非法 pay_method --');
  const badMethod = await placeOrder(token, p4.id, 'visa');
  check('pay_method=visa 返回 400', badMethod.status === 400, `status=${badMethod.status}`);

  /* ---------- g) 并发/重复下单同一商品，第二个 409 ---------- */
  console.log('\n-- g) 并发重复下单同一商品 --');
  const [g1, g2] = await Promise.all([
    placeOrder(token, p4.id, 'wechat'),
    placeOrder(token, p4.id, 'wechat'),
  ]);
  const statuses = [g1.status, g2.status].sort((a, b) => a - b).join(',');
  check('并发两单：一个 201、一个 409', statuses === '201,409', `statuses=${statuses}`);
  const gWin = g1.status === 201 ? g1.json?.order : g2.json?.order;
  if (gWin?.id) {
    await req('PATCH', `/api/orders/${gWin.id}`, { token, body: { action: 'cancel' } });
  }

  /* ---------- 汇总 ---------- */
  console.log(`\n[test-payment] 合计 PASS=${pass}  FAIL=${fail}  总用例=${pass + fail}`);
  if (fail > 0) {
    console.log(`失败用例：${failures.join('；')}`);
    process.exit(1);
  }
  process.exit(0);
}

main().catch((err) => {
  console.error('[test-payment] 脚本异常：', err);
  process.exit(1);
});
