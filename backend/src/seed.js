/**
 * 种子数据：初始化分类、用户、商品（含图片）、收藏、留言、订单、浏览记录
 * 用法：node src/seed.js   （会清空现有数据后重建）
 */
import bcrypt from 'bcryptjs';
import { db } from './db.js';
import { PY_URL } from './config.js';

const pad = (n) => String(n).padStart(2, '0');
const fmt = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`;
const daysAgo = (n, hour = 10, minute = 0) => {
  const d = new Date();
  d.setDate(d.getDate() - n);
  d.setHours(hour, minute, 0, 0);
  return fmt(d);
};

/* ---------- 分类 ---------- */
const categories = [
  ['数码 3C', 'Monitor', '#4f9d69', 1],
  ['图书教材', 'Reading', '#3b82f6', 2],
  ['运动户外', 'Basketball', '#f59e0b', 3],
  ['服饰鞋包', 'ShoppingBag', '#ec4899', 4],
  ['生活家居', 'House', '#8b5cf6', 5],
  ['乐器', 'Headset', '#14b8a6', 6],
  ['美妆个护', 'MagicStick', '#f43f5e', 7],
  ['其他好物', 'MoreFilled', '#64748b', 8]
];

/* ---------- 用户 ---------- */
const hash = bcrypt.hashSync('123456', 8);
const users = [
  ['xiaolin', '林小满', '东校区', '大四老学长，毕业季出清，价格都好商量～', daysAgo(90, 9)],
  ['xiaoyu', '余小鱼', '西校区', '爱折腾数码和乐器的大三女生', daysAgo(80, 14)],
  ['xiaozhou', '周阿澈', '东校区', '骑行 / 篮球爱好者，诚心交易', daysAgo(70, 20)],
  ['demo', '拾光体验官', '东校区', '这是给你准备的演示账号，密码 123456', daysAgo(30, 8)]
];

/* ---------- 商品 ---------- */
const products = [
  {
    seller: 'xiaolin', cat: '数码 3C', title: 'iPad 9 64G 深空灰 9成新 带保护壳',
    desc: '今年 3 月买的 iPad 9，64G 深空灰。平时只用来上网课、记笔记和看 PDF，屏幕全程贴膜无划痕，电池健康 95%。附送原装充电器、磁吸保护壳和 Apple Pencil 一代（九成新）。支持当面验机，东校区图书馆门口交易。',
    price: 1350, orig: 2499, cond: '九成新', loc: '东校区·图书馆', days: 9, views: 326,
    imgs: ['p01-a.jpg', 'p01-b.jpg']
  },
  {
    seller: 'xiaoyu', cat: '数码 3C', title: '罗技 G610 机械键盘 青轴 白光背光',
    desc: '罗技 G610 青轴机械键盘，手感清脆，打字非常解压（宿舍慎用）。全键无冲，白色背光可调，键帽无打油，功能全部正常。换了无线键盘所以出掉，送原装手托。',
    price: 199, orig: 499, cond: '九成新', loc: '西校区·二食堂', days: 8, views: 241,
    imgs: ['p02-a.jpg']
  },
  {
    seller: 'xiaozhou', cat: '运动户外', title: '喜德盛 山地自行车 27速 铝合金车架',
    desc: '喜德盛逐日 300，27 速，17 寸铝合金车架，适合 170-180cm。上个月刚做过保养（换刹车线、上油），轮胎磨损不大。带车锁和打气筒，毕业带不走，诚心出。',
    price: 420, orig: 1298, cond: '八成新', loc: '东校区·南区宿舍', days: 7, views: 198,
    imgs: ['p03-a.jpg']
  },
  {
    seller: 'xiaolin', cat: '生活家居', title: '护眼台灯 三档色温 可调亮度 宿舍神器',
    desc: '宿舍用了一学期的护眼台灯，国 AA 级照度，三档色温、无级调光，带 USB 充电口，灯管无暗点。因为要搬去实习宿舍用不上，便宜出。',
    price: 45, orig: 129, cond: '九成新', loc: '东校区·图书馆', days: 7, views: 87,
    imgs: ['p04-a.jpg']
  },
  {
    seller: 'xiaoyu', cat: '乐器', title: '雅马哈 F310 民谣吉他 41寸 送琴包',
    desc: '雅马哈 F310 伴奏神器，音色清亮，琴颈直、弦距舒适，买来弹了半年，指板干净无裂纹。附送原装琴包、背带、变调夹和两套新弦。',
    price: 550, orig: 1100, cond: '九成新', loc: '西校区·二食堂', days: 6, views: 265,
    imgs: ['p05-a.jpg']
  },
  {
    seller: 'xiaozhou', cat: '运动户外', title: '斯伯丁篮球 + 羽毛球拍一对（打包出）',
    desc: '斯伯丁 7 号篮球（打了不到十次，气足）+ 两支羽毛球拍（已穿线，送三个球）。搬家打包甩卖，不单出。',
    price: 88, orig: 260, cond: '八成新', loc: '东校区·南区宿舍', days: 6, views: 154,
    imgs: ['p06-a.jpg']
  },
  {
    seller: 'xiaolin', cat: '图书教材', title: '同济《高等数学》上下册 + 同步习题册（含笔记）',
    desc: '同济第七版高数上下册，配套习题全解，书上工整笔记和重点标注都整理好了，考研复习直接能用。无缺页无涂鸦，书脊完好。',
    price: 35, orig: 98, cond: '八成新', loc: '东校区·图书馆', days: 5, views: 189,
    imgs: ['p07-a.jpg']
  },
  {
    seller: 'xiaoyu', cat: '数码 3C', title: '索尼 WH-1000XM4 头戴降噪耳机 铂金银',
    desc: '索尼 XM4 降噪耳机，降噪和音质都很能打，通勤/图书馆神器。耳罩无磨损，充一次电能用一周，箱说全，附送原装收纳盒和音频线。',
    price: 899, orig: 2299, cond: '九成新', loc: '西校区·二食堂', days: 4, views: 412,
    imgs: ['p08-a.jpg', 'p08-b.jpg']
  },
  {
    seller: 'xiaozhou', cat: '数码 3C', title: '小米 24 寸 1080P 显示器 75Hz',
    desc: '小米 23.8 寸显示器，1080P、75Hz、低蓝光，无坏点无亮点，配 HDMI 线和底座。升级了 2K 屏故出，可送到宿舍楼下。',
    price: 320, orig: 699, cond: '九成新', loc: '东校区·南区宿舍', days: 3, views: 176,
    imgs: ['p09-a.jpg']
  },
  {
    seller: 'xiaolin', cat: '数码 3C', title: '佳能 EOS 200D 单反套机（18-55 镜头）',
    desc: '佳能 200D 白色单反，快门约 4000 次，一直贴膜使用，成色很好。套机含 18-55mm 镜头、原装电池和充电器、相机包、32G 内存卡。适合拍人像和校园风光。',
    price: 2600, orig: 3999, cond: '九成新', loc: '东校区·图书馆', days: 2, views: 287,
    imgs: ['p10-a.jpg', 'p10-b.jpg']
  },
  {
    seller: 'xiaoyu', cat: '运动户外', title: '长板滑板 枫木 42 寸 适合新手',
    desc: '42 寸枫木长板，板面完整无断裂，轮子顺滑，适合刷街和校园代步，上手很快。买来滑了两次就吃灰了…',
    price: 160, orig: 399, cond: '九成新', loc: '西校区·二食堂', days: 2, views: 121,
    imgs: ['p11-a.jpg']
  },
  {
    seller: 'xiaozhou', cat: '数码 3C', title: '复古迷你蓝牙音箱 重低音 续航 10 小时',
    desc: '复古收音机造型的蓝牙 5.0 音箱，音质澎湃，续航 8-10 小时，已出闲置，功能一切正常。',
    price: 75, orig: 199, cond: '九成新', loc: '东校区·南区宿舍', days: 1, views: 95,
    imgs: ['p12-a.jpg']
  },
  {
    seller: 'xiaolin', cat: '服饰鞋包', title: '通勤双肩电脑包 15.6 寸 防水',
    desc: '15.6 寸电脑包，防泼水面料，带海绵隔层，可装笔记本+平板+充电宝，拉链顺滑。黑色百搭，成色如图。',
    price: 40, orig: 109, cond: '九成新', loc: '东校区·图书馆', days: 1, views: 63,
    imgs: ['p13-a.jpg']
  },
  {
    seller: 'xiaoyu', cat: '服饰鞋包', title: '冬季白鸭绒羽绒服 全新未剪吊牌 XL码',
    desc: '全新的白色短款羽绒服，90% 白鸭绒，买大了没穿过，吊牌还在，适合男生 175-180 穿。',
    price: 210, orig: 459, cond: '全新', loc: '西校区·二食堂', days: 0, views: 44,
    imgs: ['p14-a.jpg']
  }
];

/* ---------- 同步写入：清空 + 分类/用户/商品/图片/收藏/留言/订单/浏览记录，整体放进一个事务 ---------- */
const seedSync = db.transaction(() => {
  for (const t of ['verify_logs', 'browse_logs', 'orders', 'messages', 'favorites', 'product_images', 'products', 'categories', 'users']) {
    db.exec(`DELETE FROM ${t}`);
  }
  db.exec("DELETE FROM sqlite_sequence WHERE name IN ('users','categories','products','product_images','messages','orders','browse_logs')");

  const insCat = db.prepare('INSERT INTO categories (name, icon, color, sort) VALUES (?, ?, ?, ?)');
  for (const c of categories) insCat.run(...c);

  const insUser = db.prepare('INSERT INTO users (username, password_hash, nickname, campus, bio, created_at) VALUES (?, ?, ?, ?, ?, ?)');
  users.forEach((u) => insUser.run(u[0], hash, u[1], u[2], u[3], u[4]));
  const uid = Object.fromEntries(db.prepare('SELECT username, id FROM users').all().map((r) => [r.username, r.id]));
  const catId = Object.fromEntries(db.prepare('SELECT name, id FROM categories').all().map((r) => [r.name, r.id]));

  const insProduct = db.prepare(
    'INSERT INTO products (user_id, category_id, title, description, price, original_price, cond, location, status, views, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)'
  );
  const insImg = db.prepare('INSERT INTO product_images (product_id, url, sort) VALUES (?, ?, ?)');
  for (const p of products) {
    const info = insProduct.run(uid[p.seller], catId[p.cat], p.title, p.desc, p.price, p.orig, p.cond, p.loc, 'on_sale', p.views, daysAgo(p.days, 9 + (p.days % 8), 15));
    const id = Number(info.lastInsertRowid);
    p.id = id;
    p.imgs.forEach((img, i) => insImg.run(id, `/uploads/seed/${img}`, i));
  }
  const byN = (n) => products[n - 1].id;

  /* ---------- 收藏 ---------- */
  const insFav = db.prepare('INSERT INTO favorites (user_id, product_id, created_at) VALUES (?, ?, ?)');
  insFav.run(uid.demo, byN(1), daysAgo(3, 12));
  insFav.run(uid.demo, byN(5), daysAgo(2, 15));
  insFav.run(uid.demo, byN(10), daysAgo(1, 20));
  insFav.run(uid.xiaolin, byN(2), daysAgo(4, 11));
  insFav.run(uid.xiaolin, byN(8), daysAgo(1, 9));
  insFav.run(uid.xiaoyu, byN(1), daysAgo(5, 16));
  insFav.run(uid.xiaoyu, byN(9), daysAgo(2, 10));

  /* ---------- 留言 ---------- */
  const insMsg = db.prepare('INSERT INTO messages (product_id, user_id, content, created_at) VALUES (?, ?, ?, ?)');
  insMsg.run(byN(1), uid.demo, '同学你好，iPad 还在吗？电池健康多少？', daysAgo(2, 10, 12));
  insMsg.run(byN(1), uid.xiaolin, '在的！健康 95%，可以当面验机，图书馆门口随时都行～', daysAgo(2, 10, 40));
  insMsg.run(byN(8), uid.demo, '降噪还正常吗？配件全不全？', daysAgo(1, 21, 3));
  insMsg.run(byN(8), uid.xiaoyu, '正常，箱说配件都在，欢迎来试听。', daysAgo(1, 21, 30));
  insMsg.run(byN(3), uid.xiaolin, '车子能骑去西校区吗？', daysAgo(3, 14, 22));
  insMsg.run(byN(3), uid.xiaozhou, '没问题，刚保养过，刹车很灵。', daysAgo(3, 15, 5));
  insMsg.run(byN(5), uid.demo, '吉他能不能小刀一点？', daysAgo(1, 9, 18));
  insMsg.run(byN(5), uid.xiaoyu, '诚心要的话 520 拿走，送变调夹。', daysAgo(1, 9, 55));

  /* ---------- 订单 ---------- */
  const insOrder = db.prepare('INSERT INTO orders (product_id, buyer_id, seller_id, price, status, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)');
  const setStatus = db.prepare('UPDATE products SET status = ? WHERE id = ?');

  // 已完成：高数书（demo 买）、篮球组合（demo 买）、蓝牙音箱（xiaoyu 买）
  insOrder.run(byN(7), uid.demo, uid.xiaolin, products[6].price, 'completed', daysAgo(5, 15), daysAgo(5, 18));
  setStatus.run('sold', byN(7));
  insOrder.run(byN(6), uid.demo, uid.xiaozhou, products[5].price, 'completed', daysAgo(3, 11), daysAgo(3, 16));
  setStatus.run('sold', byN(6));
  insOrder.run(byN(12), uid.xiaoyu, uid.xiaozhou, products[11].price, 'completed', daysAgo(1, 13), daysAgo(1, 15));
  setStatus.run('sold', byN(12));

  // 已取消：滑板（xiaolin 下单后又取消）
  insOrder.run(byN(11), uid.xiaolin, uid.xiaoyu, products[10].price, 'cancelled', daysAgo(2, 10), daysAgo(2, 12));

  // 进行中：显示器（demo 下单，待确认收货）
  insOrder.run(byN(9), uid.demo, uid.xiaozhou, products[8].price, 'pending', daysAgo(0, 11), daysAgo(0, 11));
  setStatus.run('reserved', byN(9));

  /* ---------- 浏览记录（Python 推荐服务会用到） ---------- */
  const insBrowse = db.prepare('INSERT INTO browse_logs (user_id, product_id, created_at) VALUES (?, ?, ?)');
  [
    [uid.demo, byN(1), 4], [uid.demo, byN(2), 4], [uid.demo, byN(8), 3], [uid.demo, byN(10), 2], [uid.demo, byN(9), 1], [uid.demo, byN(3), 1],
    [uid.xiaolin, byN(2), 3], [uid.xiaolin, byN(8), 3], [uid.xiaolin, byN(9), 1],
    [uid.xiaoyu, byN(1), 4], [uid.xiaoyu, byN(10), 2], [uid.xiaoyu, byN(4), 1],
    [uid.xiaozhou, byN(1), 2], [uid.xiaozhou, byN(2), 2], [uid.xiaozhou, byN(5), 1]
  ].forEach(([u, p, d], i) => insBrowse.run(u, p, daysAgo(d, 20, (i * 7) % 60)));
});
seedSync();

/* ---------- 尝试让 Python 图像服务给每个商品提取主色调（异步，放在事务外；失败保留兜底色） ---------- */
async function detectColor(imgFile) {
  try {
    const r = await fetch(`${PY_URL}/dominant-color?file=${encodeURIComponent(`seed/${imgFile}`)}`, { signal: AbortSignal.timeout(1500) });
    if (!r.ok) return '';
    const j = await r.json();
    return j.hex || '';
  } catch {
    return '';
  }
}
const fallbackColors = ['#5b7b9a', '#2f4159', '#7a8b5a', '#c9a24b', '#b78544', '#b06a3b', '#3f7cac', '#8a94a6', '#4b5563', '#9aa0a6', '#c76b4a', '#8c6a4f', '#5d5f66', '#b9a48b'];
const updColor = db.prepare('UPDATE products SET theme_color = ? WHERE id = ?');
for (let i = 0; i < products.length; i++) {
  const p = products[i];
  const hex = (await detectColor(p.imgs[0])) || fallbackColors[i % fallbackColors.length];
  updColor.run(hex, p.id);
}

console.log(`种子数据初始化完成：分类 ${categories.length} 个，用户 ${users.length} 个，商品 ${products.length} 件，图片 ${products.reduce((s, p) => s + p.imgs.length, 0)} 张`);
console.log('演示账号：demo / 123456 （其他账号 xiaolin、xiaoyu、xiaozhou 密码同为 123456）');
