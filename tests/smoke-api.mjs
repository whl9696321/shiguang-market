/**
 * 拾光集市 · 后端 API 端到端冒烟测试（纯 Node 22，无第三方依赖）
 *
 * 运行：
 *   BASE_URL=http://127.0.0.1:3199 node tests/smoke-api.mjs
 *
 * 覆盖：健康检查 / 分类 / 商品列表（分页、关键字、分类、排序、pageSize 上限）/ 商品详情 /
 * 汇编校验码 / 登录与鉴权 / 收藏 / 留言 / 下单-待支付-模拟支付-取消全流程 / 看板 / 服务状态 / 404。
 * 单个用例打印 PASS/FAIL；任一失败则进程退出码 1。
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

function okJson(j) {
  return j && typeof j === 'object';
}

async function main() {
  console.log(`[smoke-api] BASE_URL = ${BASE_URL}`);

  /* ---------- 1. 健康检查 ---------- */
  const health = await req('GET', '/api/health');
  check('GET /api/health 200 且 ok=true', health.status === 200 && health.json?.ok === true,
    `status=${health.status}`);

  /* ---------- 2. 分类列表（应为 8 个） ---------- */
  const cats = await req('GET', '/api/categories');
  const catList = cats.json?.list || [];
  check('GET /api/categories 200', cats.status === 200, `status=${cats.status}`);
  check('分类数量为 8', Array.isArray(catList) && catList.length === 8,
    `实际 ${catList.length}`);

  /* ---------- 3. 商品列表 ---------- */
  // 3.1 默认分页
  const listDefault = await req('GET', '/api/products');
  const d = listDefault.json || {};
  check('GET /api/products 默认 200', listDefault.status === 200, `status=${listDefault.status}`);
  check('默认分页字段完整', okJson(d) && Number.isInteger(d.total) && Number.isInteger(d.page) && Number.isInteger(d.pageSize),
    JSON.stringify({ total: d.total, page: d.page, pageSize: d.pageSize }));

  // 3.2 关键字
  const kw = 'iPad';
  const byKeyword = await req('GET', `/api/products?keyword=${encodeURIComponent(kw)}`);
  const kwList = byKeyword.json?.list || [];
  check(`关键字「${kw}」有结果`, byKeyword.status === 200 && kwList.length > 0, `共 ${kwList.length} 条`);
  const kwHit = kwList.every((p) => `${p.title} ${p.description || ''}`.includes(kw));
  check(`关键字「${kw}」结果均匹配`, kwHit);

  // 3.3 分类
  const firstCatId = catList[0]?.id;
  const byCat = await req('GET', `/api/products?category=${firstCatId}`);
  const catProducts = byCat.json?.list || [];
  check(`分类 id=${firstCatId} 查询 200`, byCat.status === 200);
  check('分类结果属于该分类', catProducts.every((p) => p.category_id === firstCatId),
    `首条 category_id=${catProducts[0]?.category_id}`);

  // 3.4 排序 price_asc
  const byAsc = await req('GET', '/api/products?sort=price_asc');
  const ascList = byAsc.json?.list || [];
  const prices = ascList.map((p) => Number(p.price));
  const sortedAsc = prices.every((v, i, arr) => i === 0 || arr[i - 1] <= v);
  check('sort=price_asc 价格非递减', byAsc.status === 200 && sortedAsc, `prices=${prices.slice(0, 5).join(',')}`);

  // 3.5 pageSize 上限：后端钳制到 50
  const bigPage = await req('GET', '/api/products?pageSize=999');
  check('pageSize=999 被钳制到 50', bigPage.status === 200 && bigPage.json?.pageSize === 50,
    `pageSize=${bigPage.json?.pageSize}`);

  /* ---------- 4. 商品详情 ---------- */
  const firstProduct = ascList[0] || byKeyword.json?.list?.[0] || kwList[0];
  let productDetail = null;
  if (firstProduct) {
    const detail = await req('GET', `/api/products/${firstProduct.id}`);
    productDetail = detail.json?.product || null;
    const seller = detail.json?.seller;
    const sellerStats = detail.json?.sellerStats;
    check('GET /api/products/:id 200', detail.status === 200, `status=${detail.status}`);
    check('详情含 images 数组', Array.isArray(productDetail?.images));
    check('详情含 seller 卖家对象', okJson(seller) && typeof seller.username === 'string');
    check('详情含 sellerStats', okJson(sellerStats));
  } else {
    check('商品详情（存在可测商品）', false, '列表为空');
  }

  /* ---------- 5. 汇编校验码 ---------- */
  const asm = await req('GET', '/api/asm/verify?price=199');
  check('GET /api/asm/verify?price=199 200', asm.status === 200, `status=${asm.status}`);
  check('校验码 === SG-7869', asm.json?.code === 'SG-7869', `实际 code=${asm.json?.code}`);

  /* ---------- 6. 登录与鉴权 ---------- */
  const login = await req('POST', '/api/auth/login', { body: { username: 'demo', password: '123456' } });
  const token = login.json?.token;
  check('POST /api/auth/login 200 并返回 token', login.status === 200 && typeof token === 'string' && token.length > 0,
    `status=${login.status}`);

  const me = await req('GET', '/api/auth/me', { token });
  check('GET /api/auth/me 含 user 与 stats', me.status === 200 && okJson(me.json?.user) && okJson(me.json?.stats),
    `status=${me.status}`);
  const stat = me.json?.stats || {};
  check('stats 含 listed/onSale/bought/sold/favorites',
    ['listed', 'onSale', 'bought', 'sold', 'favorites'].every((k) => Number.isInteger(stat[k])));

  const badLogin = await req('POST', '/api/auth/login', { body: { username: 'demo', password: 'wrong-pass' } });
  check('错误密码返回 401', badLogin.status === 401, `status=${badLogin.status}`);

  const noToken = await req('GET', '/api/auth/me');
  check('未带 token 访问 /api/auth/me 返回 401', noToken.status === 401, `status=${noToken.status}`);

  /* ---------- 7. 收藏切换 ---------- */
  const meProducts = await req('GET', '/api/products?seller=me', { token });
  const myOwn = meProducts.json?.list || [];
  const eligible = [];
  for (const item of myOwn.length ? [] : (ascList || [])) {
    const d2 = await req('GET', `/api/products/${item.id}`);
    const p = d2.json?.product;
    if (p && p.seller?.username !== 'demo' && p.status === 'on_sale') eligible.push(p);
  }
  const favTarget = eligible[0];
  if (favTarget) {
    const favAdd = await req('POST', `/api/products/${favTarget.id}/favorite`, { token });
    check('POST 收藏切换 favorited=true', favAdd.status === 200 && favAdd.json?.favorited === true,
      `status=${favAdd.status}`);

    const favList = await req('GET', '/api/favorites', { token });
    const favIds = (favList.json?.list || []).map((x) => x.id);
    check('GET /api/favorites 包含刚收藏商品', favIds.includes(favTarget.id), `ids=${favIds.join(',')}`);

    const favDel = await req('POST', `/api/products/${favTarget.id}/favorite`, { token });
    check('再次 POST 取消收藏 favorited=false', favDel.status === 200 && favDel.json?.favorited === false);
    const favList2 = await req('GET', '/api/favorites', { token });
    const favIds2 = (favList2.json?.list || []).map((x) => x.id);
    check('取消后收藏列表不再包含', !favIds2.includes(favTarget.id));
  } else {
    console.log('SKIP  收藏切换：当前无可测的他人在售商品');
  }

  /* ---------- 8. 留言 ---------- */
  if (favTarget) {
    const msg = await req('POST', `/api/products/${favTarget.id}/messages`, {
      token,
      body: { content: 'QA 自动化测试留言（可重复运行）' },
    });
    check('POST 留言 201 且返回 message', msg.status === 201 && okJson(msg.json?.message),
      `status=${msg.status}`);
    check('留言内容回显', typeof msg.json?.message?.content === 'string' && msg.json.message.content.length > 0);
  } else {
    console.log('SKIP  留言：当前无可测的他人在售商品');
  }

  /* ---------- 9. 订单流程：下单 → pending_payment/预留 → mock-pay → pending → 取消 → 恢复 on_sale ---------- */
  if (favTarget) {
    // 9.1 非法：买自己的商品（若 demo 有自己发布的商品）
    if (myOwn.length > 0) {
      const ownId = myOwn[0].id;
      const buyOwn = await req('POST', '/api/orders', { token, body: { product_id: ownId } });
      check('购买自己发布的商品返回 400', buyOwn.status === 400, `status=${buyOwn.status}`);
    } else {
      console.log('SKIP  买自己商品 400：demo 账号当前没有自己发布的商品');
    }

    // 9.2 非法：不存在的商品
    const buyMissing = await req('POST', '/api/orders', { token, body: { product_id: 999999 } });
    check('对不存在商品下单返回 404', buyMissing.status === 404, `status=${buyMissing.status}`);

    // 9.3 正常下单（微信支付）
    const orderRes = await req('POST', '/api/orders', { token, body: { product_id: favTarget.id, pay_method: 'wechat' } });
    check('POST /api/orders 201', orderRes.status === 201, `status=${orderRes.status}`);
    const orderId = orderRes.json?.order?.id;
    const pay = orderRes.json?.payment;
    check('返回订单对象含 id', Number.isInteger(orderId));
    check('下单后订单 status=pending_payment', orderRes.json?.order?.status === 'pending_payment',
      `status=${orderRes.json?.order?.status}`);
    check('下单返回 payment 对象', pay && typeof pay === 'object', `payment=${JSON.stringify(pay).slice(0, 120)}`);
    check('payment.provider 为 wechat/alipay', ['wechat', 'alipay'].includes(pay?.provider),
      `provider=${pay?.provider}`);
    check('二维码 qr_data_url 为 PNG data URL', typeof pay?.qr_data_url === 'string'
      && pay.qr_data_url.startsWith('data:image/png;base64,'), `qr_data_url 前缀=${pay?.qr_data_url?.slice(0, 30)}`);
    check('payment.expires_at 为未来时间', Number(pay?.expires_at) > Date.now(),
      `expires_at=${pay?.expires_at}`);

    const afterBuy = await req('GET', `/api/products/${favTarget.id}`);
    check('下单后商品状态为 reserved', afterBuy.json?.product?.status === 'reserved',
      `status=${afterBuy.json?.product?.status}`);

    const buyerOrders = await req('GET', '/api/orders?role=buyer', { token });
    const orderIds = (buyerOrders.json?.list || []).map((o) => o.id);
    check('买家订单列表包含该订单', orderIds.includes(orderId), `ids=${orderIds.join(',')}`);

    // 9.4 模拟扫码支付成功
    const mock = await req('POST', `/api/payments/${pay?.qr_token}/mock-pay`);
    check('POST mock-pay 200', mock.status === 200, `status=${mock.status}`);
    check('支付后订单 status=pending（待收货）', mock.json?.order?.status === 'pending',
      `status=${mock.json?.order?.status}`);
    check('支付后 payment.status=paid', mock.json?.payment?.status === 'paid',
      `status=${mock.json?.payment?.status}`);

    // 9.5 取消订单，商品恢复 on_sale
    const cancel = await req('PATCH', `/api/orders/${orderId}`, { token, body: { action: 'cancel' } });
    check('PATCH 取消订单 200', cancel.status === 200, `status=${cancel.status}`);

    const afterCancel = await req('GET', `/api/products/${favTarget.id}`);
    check('取消后商品恢复 on_sale', afterCancel.json?.product?.status === 'on_sale',
      `status=${afterCancel.json?.product?.status}`);
  } else {
    console.log('SKIP  订单流程：当前无可测的他人在售商品');
  }

  /* ---------- 10. 看板概览 ---------- */
  const dash = await req('GET', '/api/dashboard/overview');
  check('GET /api/dashboard/overview 200', dash.status === 200, `status=${dash.status}`);
  check('看板含 local 字段', okJson(dash.json?.local));
  check('看板含 generatedAt', typeof dash.json?.generatedAt === 'string' && dash.json.generatedAt.length > 0);

  /* ---------- 11. 辅助服务状态（结构校验，允许 offline/null） ---------- */
  const status = await req('GET', '/api/services/status');
  check('GET /api/services/status 200', status.status === 200, `status=${status.status}`);
  const st = status.json || {};
  check('status 含 backend/python/java/asm 四个键',
    ['backend', 'python', 'java', 'asm'].every((k) => k in st), `keys=${Object.keys(st).join(',')}`);

  /* ---------- 12. 未知接口 404 ---------- */
  const unknown = await req('GET', '/api/this-route-does-not-exist');
  check('未知接口返回 404', unknown.status === 404, `status=${unknown.status}`);

  /* ---------- 汇总 ---------- */
  console.log(`\n[smoke-api] 合计 PASS=${pass}  FAIL=${fail}  总用例=${pass + fail}`);
  if (fail > 0) {
    console.log(`失败用例：${failures.join('；')}`);
    process.exit(1);
  }
  process.exit(0);
}

main().catch((err) => {
  console.error('[smoke-api] 脚本异常：', err);
  process.exit(1);
});
