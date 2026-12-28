# 拾光集市 · Java 主后端与扫码支付契约（2026-12-28）

> 本文件是并行开发期间所有子智能体共同遵守的接口/数据/文件边界。旧 Node 实现已彻底移除，项目现在只保留当前 Java 主后端实现（`backend/src/com/shiguang/`）。

## 1. 目标结构

- `frontend/`：Vue 3 SPA（Vite preview 4173，`/api`、`/uploads` 代理到 Java 主后端 3000）。
- `backend/`：**Java 主后端**（唯一写库服务，端口 3000）
  - 源码：`backend/src/com/shiguang/*.java`
  - 依赖：`backend/lib/`（sqlite-jdbc 3.55.0.0、slf4j-api/nop、gson-2.11.0、jbcrypt-0.4、zxing-core/javase-3.5.3）
  - 编译产物：`backend/out/`（gitignore）
  - 数据：`backend/data/market.db`（原有 9 表 + 新增 `payments` 表）；图片：`backend/uploads/`
  - 入口类：`com.shiguang.Main`；启动：`java -Dfile.encoding=UTF-8 -cp "out;lib/*" com.shiguang.Main`
- `java-service/`：Java 统计服务（端口 8002，保持原 `/health`、`/stats/overview`、`/stats/credit` 不变，只读 SQLite）。
- `py-service/`：Python 图像/推荐服务（端口 8001，不变）。
- `asm/`：x86-64 汇编 `verify.exe`（不变）。
- **Node.js 仅作为前端 Vite 构建/预览工具，不再运行任何后端服务。**

## 2. 支付业务（微信 / 支付宝，限时 5 分钟二维码，演示模拟支付）

本机没有真实微信/支付宝商户号与密钥，因此采用**可演示的模拟扫码支付**，所有界面必须明确标注“演示环境 · 模拟支付，不会产生真实扣款”。

### 状态机

- 下单：`POST /api/orders` → 新建订单 `orders.status='pending_payment'`，商品 `products.status='reserved'`，同时写入 `payments`：
  - `provider`：`wechat` | `alipay`
  - `status='pending'`，`amount=product.price`
  - `expires_at`：当前毫秒时间戳 + `Config.PAYMENT_TTL_SECONDS * 1000`（默认 300 秒 = 5 分钟；测试可用环境变量 `SG_PAYMENT_TTL_SECONDS` 覆写）
  - `qr_token`：32 位随机 hex（SecureRandom），`qr_content = Config.PUBLIC_BASE_URL + "/pay/" + qr_token`
- 展示二维码：`GET /api/payments/{token}`（公开，凭不可猜 token）返回 `qr_data_url`（ZXing 生成的 PNG data URL）、`remaining_seconds`。
- 模拟扫码成功：`POST /api/payments/{token}/mock-pay` → 事务内 `payments.status='paid', paid_at=now`、`orders.status='pending'`（待买家确认收货）；商品保持 `reserved`。重复支付幂等返回 200 + `alreadyPaid:true`。
- 5 分钟超时：后台调度器（每 1 秒）+ 每次订单/支付查询前惰性调用 `PaymentService.expireOverdue()`：
  - `payments.status: pending -> expired`
  - `orders.status: pending_payment -> cancelled`（`updated_at` 更新）
  - `products.status: reserved -> on_sale`（仅当商品仍为 reserved）
  - 对已过期 payment 再支付返回 `409`：`支付二维码已过期，订单已自动取消`。
- 主动取消：`PATCH /api/orders/{id}` `action=cancel`，买/卖家均可，仅 `pending_payment` 或 `pending` 可取消；`payments.status: pending -> closed`；订单 `cancelled`；商品 `reserved -> on_sale`。
- 确认收货：`PATCH /api/orders/{id}` `action=complete`，仅买家，仅 `pending` 状态可完成（旧种子 pending 订单无 payments 记录也允许）；订单 `completed`；商品 `reserved -> sold`。
- 旧种子订单：`pending`（无 payment 行）保持可确认收货/取消；订单查询里支付字段为 null。

### 表结构（`Schema.java` 已创建）

`payments`：`id, order_id UNIQUE, provider, amount, status, qr_token UNIQUE, qr_content, expires_at INTEGER(ms), paid_at, created_at, updated_at`。

### 订单返回对象 `ORDER_VIEW`

在旧字段（`id, product_id, buyer_id, seller_id, price, status, created_at, updated_at, product_title, product_status, theme_color, cover, buyer_nickname, seller_nickname`）基础上追加：

- `pay_method`（= payments.provider，可为 null）
- `payment_status`（pending/paid/expired/closed，可为 null）
- `payment_provider`
- `payment_qr_token`
- `payment_expires_at`（ms，可为 null）
- `payment_paid_at`（可为 null）
- `remaining_seconds`（仅 pending 时有意义：`max(0, ceil((expires_at-now)/1000))`，否则 0）

### 支付返回对象 `PAYMENT_VIEW`

`id, order_id, provider, provider_name（微信支付/支付宝）, amount, status, qr_token, qr_content, qr_data_url（演示二维码 PNG data URL，仅 pending 时生成，其余可为 null）, expires_at, remaining_seconds, paid_at, created_at, simulated:true, notice:"演示环境 · 模拟支付，不会产生真实扣款"`。

## 3. REST 接口契约

统一 JSON；鉴权 `Authorization: Bearer <JWT>`；错误统一 `{ "message": "..." }`；CORS、安全头、`/api` no-store、`/uploads/**` 静态图片由 `Main.java` 统一处理。`ApiException` 抛错由 `Main` 转换成状态码。

### 认证 `/api/auth`（`AuthRoutes`）

- `POST /api/auth/register` `{username,password,nickname,campus}`：用户名校验 `^[a-zA-Z0-9_]{3,20}$`，密码 6-72，昵称/校区 ≤24；重复 409 `用户名已被注册`；bcrypt 哈希；201 `{token,user}`。
- `POST /api/auth/login` `{username,password}`：401 `用户名或密码错误`；200 `{token,user}`。
- `GET /api/auth/me`：需登录；200 `{user,stats}`，stats 含 `listed,onSale,bought,sold,favorites`（整数）。
- `PUT /api/auth/me`：需登录；可改 nickname/campus/bio/avatar，长度校验同旧版（400）；200 `{user}`。
- `publicUser` 不含 password_hash：`id,username,nickname,avatar,campus,bio,created_at`。

### 商品 `/api/products`（`ProductRoutes`）

- `GET /api/products`：query `keyword,category,sort,page,pageSize,seller,status`；`status` 默认 `on_sale`，允许 `all/on_sale/reserved/sold`，否则 400；`seller=me` 需登录；`keyword` LIKE 转义 `%\`；`sort`：`new/hot/price_asc/price_desc`；page/pagesize 钳制（≥1，≤50）；返回 `{list,total,page,pageSize,totalPages}`。卡片字段同旧版（含 `seller_nickname,seller_avatar,seller_campus,category_name,cover,favorite_count`）。
- `GET /api/products/{id}`：浏览+1，登录用户写 browse_logs；返回 `{product:{...,images:[url]},seller,sellerStats:{onSale,sold},isFavorited}`。
- `POST /api/products`：需登录；multipart；字段 `title,description,price,original_price,condition,location,category_id,images`；标题 2-40 字、描述 ≤800、价格 (0,1000000]、分类存在、至少 1 张图、最多 6 张、单张 ≤5MB、仅 `image/*`；`condition` 默认“九成新”；失败清理已写文件；事务插入商品+图片；返回 201 `{id, theme_color}`；调用 `Config.PY_URL + "/dominant-color?file=" + 相对 uploads 路径` 提取主色调，失败留空。
- `PATCH /api/products/{id}/status`：需登录；`{status}` 仅 `on_sale|sold`；仅商品主人；`reserved` 状态拒绝 409 `商品已被预订，无法修改状态`；200 `{id,status}`。
- `DELETE /api/products/{id}`：需登录；仅主人；存在任意订单记录返回 409 `该商品已有订单记录，为保留双方交易记录不能删除`；事务删相关表与商品；清理非 seed 上传文件；200 `{ok:true}`。
- `POST /api/products/{id}/favorite`：需登录；切换收藏；200 `{favorited:true|false}`。
- `GET /api/favorites`：需登录；200 `{list,total}`（字段同旧版 favorites.js）。
- `GET /api/products/{id}/messages`：200 `{list}`。
- `POST /api/products/{id}/messages`：需登录；内容 trim 1-300；201 `{message:{id,content,created_at,nickname,avatar,user_id}}`。
- `GET /api/products/{id}/similar`：调用 `Config.PY_URL + "/recommend?product_id=&user_id=&limit=6"`（4000ms 超时），成功 `{source:"python-recommend",list}`；失败 SQL 同类目兜底 `{source:"sql-fallback",list}`。

### 订单与支付（`OrderRoutes` + `PaymentService`）

- `POST /api/orders`：需登录；`{product_id, pay_method?}`（pay_method 缺省 `wechat`，非法 400 `pay_method 只能是 wechat 或 alipay`）；买自己 400；商品不存在 404；非在售 409 `手慢了，这件宝贝已经不在售了`；事务内锁定商品 reserved + 建订单 `pending_payment` + 建 payments；返回 201 `{order: ORDER_VIEW, payment: PAYMENT_VIEW}`。
- `GET /api/orders?role=buyer|seller`：需登录；先 `expireOverdue()`；返回 `{list: ORDER_VIEW[], role}`，按 `o.id DESC`。
- `PATCH /api/orders/{id}`：需登录；`{action:"complete"|"cancel"}`；先 expireOverdue；按状态机校验；返回 `{order: ORDER_VIEW}`；错误 403/404/409 中文提示。
- `GET /api/payments/{token}`：公开；先 expireOverdue；不存在 404 `支付记录不存在`；返回 `{payment: PAYMENT_VIEW, order: ORDER_VIEW, product:{id,title,price,cover}, seller:{id,nickname}}`。
- `POST /api/payments/{token}/mock-pay`：公开（二维码即凭证）；不存在 404；status=paid → 200 幂等 `{payment, order, alreadyPaid:true}`；expired → 409 `支付二维码已过期，订单已自动取消`；closed → 409 `订单已取消，支付已关闭`；pending → 事务更新 paid/pending，返回 `{payment, order, alreadyPaid:false}`。

### 系统 `/api`（`SystemRoutes`）

- `GET /api/health`：`{ok:true, service:"shiguang-java-backend", time:ISO}`。
- `GET /api/categories`：`{list}`（按 sort,id）。
- `GET /api/services/status`：`{backend:"online", python:"online|offline", java:"online|offline", asm:"ready|missing"}`（ping `PY_URL/health`、`JAVA_URL/health`，1500ms 超时）。
- `GET /api/asm/verify?price=`：校验 price ∈ (0,10000000]，cents 为整数 ≤4294967295；执行 `Config.ASM_EXE <cents>`（5s 超时，不经 shell）；解析最后一行 JSON；成功写 verify_logs；返回 `{code, raw?, ..., price, engineLabel:"x86-64 原生汇编 (asm/verify.exe)"}`（保留汇编输出字段）。
- `GET /api/asm/credit?completed=&cancelled=&listed=`：均为 0..1000000 整数，否则 400；执行 `verify.exe --credit c x l`；返回 `{engine:"x86-64-asm",credit,completed,cancelled,listed}`。
- `GET /api/dashboard/overview`：Java 本地 SQL 聚合 `local`：`users,products,onSale,orders,completedOrders,gmv,favorites,messages,verifyCalls`（可加 `pendingPayments`）；请求 `Config.JAVA_URL + "/stats/overview"`（2500ms）成功放 `java`，失败 `java:null`；返回 `{local, java, generatedAt}`。

### 上传与静态

`/uploads/**` 由 `Main` 托管 `Config.UPLOAD_DIR`；`POST /api/products` 保存文件命名 `时间戳-6位随机.扩展名`（扩展名小写，默认 `.jpg`）；禁止删除 `seed/` 下文件。

## 4. 前端约定

- 商品详情页：点击立即购买 → 选择支付方式弹窗（微信支付 / 支付宝）→ 调 `POST /api/orders {product_id, pay_method}` → 打开支付弹窗展示二维码、金额、5 分钟倒计时、“演示环境 · 模拟支付”提示、“模拟扫码支付”按钮（调 `POST /api/payments/{token}/mock-pay`）、“我已完成支付，查看订单”。倒计时到 0 自动显示已过期并提示订单已取消；关闭后刷新商品/状态。
- 新增路由 `/pay/:token`（`PayView.vue`）：二维码扫码打开后的模拟收银台页，轮询/展示状态，点击“模拟扫码支付”完成支付，支付成功显示订单待确认收货与“去个人中心”。
- 个人中心“我买到的/我卖出的”：新状态 `pending_payment` 显示“待支付”；待支付订单显示倒计时 + “继续支付/去支付”按钮（用 `payment_qr_token` 恢复支付弹窗或跳到 `/me` 内弹窗）；`paid` 后 `pending` 显示“待确认收货”；超时后刷新显示 `cancelled` + 支付已过期。
- 看板：服务状态改为 `backend`（Java 主后端）、`python`、`java`（Java 统计服务）、`asm`；文案“Java 主后端聚合 · Java 统计服务直连 SQLite”，原始汇总左卡片改“Java 主后端 · 本地 SQL 统计”。

## 5. 启动 / 测试

- `backend/build.ps1`：`javac -encoding UTF-8 -cp "lib/*" -d out (Get-ChildItem src -Recurse -Filter *.java).FullName`（需保证中文 UTF-8）。
- `start-all.ps1`：编译 Java 主后端（源码比 class 新或 -Rebuild）→ Python 8001 → Java 统计 8002 → Java 主后端 3000（首次无库跑 `com.shiguang.Seed`）→ 前端 4173。Node 仅用于 Vite build/preview。
- `tests/run-all.ps1`：临时库 + 临时上传目录，启动 Java 主后端 3199（`-Dsg.db=... -Dsg.upload=... -Dsg.port=3199 -Dsg.paymentTtl=2`，主测试套件用默认 300 秒或单独起 TTL=2 实例测过期）、Python 8199、Java 统计 8299；运行 smoke-api.mjs、test-payment.mjs（新增）、test-py.py、test-asm.ps1。

## 6. 文件所有权（避免并行冲突）

- 后端：`AuthRoutes.java` + `ProductRoutes.java`；`OrderRoutes.java` + `PaymentService.java`；`SystemRoutes.java` + `Seed.java`。
- 前端：`ProductDetailView.vue`、`components/PaymentDialog.vue`、`views/PayView.vue`、`router/index.js`；`ProfileView.vue`、`DashboardView.vue`。
- 脚本/测试/文档/PPT 各自独立文件。
- 不要修改别人拥有的文件；需要接口变更时在 `docs/java-backend-contract.md` 之外通过消息协调或留给总智能体集成修复。