# 「拾光集市」毕业设计说明书 —— 写作底稿（事实清单）

> 所有子智能体写作前**必须完整阅读本文件**。本文件中的数字、接口、文件名、测试结论均来自项目源码与实测结果，可以放心引用；不在本文件中的事实若需写入，必须先打开 `C:\Users\test\Doubao\chats\2026-12-25\new-chat-1\shiguang-market` 下的对应源码/README 核对，**严禁编造数字、接口、表名、文献**。
> 文中统一用“拾光集市”指代本系统，用“本系统”自称；不要出现“AI 生成”“由某某模型撰写”等字样。

## 1. 项目基本信息

- 项目名称：拾光集市 · 校园二手闲置交易平台
- 论文题目：拾光集市校园二手闲置交易平台的设计与实现（20 字，不设副标题）
- 项目定位：面向高校校园的二手闲置交易 Web 平台，覆盖“浏览—搜索—发布—沟通—下单—扫码支付—确认收货—评价信用—数据看板”的完整闭环
- 项目根目录（相对论文章节）：`shiguang-market/`
- GitHub 仓库：https://github.com/whl9696321/shiguang-market （公开仓库，main 分支，7 次提交）
- 在线演示/运行入口：Vite preview 4173 端口（`http://127.0.0.1:4173`），前端 `/api` 与 `/uploads` 经 Vite 代理到 Java 主后端 3000 端口

## 2. 技术栈（五语言/五服务）

| 层 | 技术 | 端口 | 说明 |
|---|---|---|---|
| 前端 | Vue 3 `<script setup>` + Vue Router 4 + Pinia + Element Plus + ECharts（按需引入）+ Axios + Vite | 4173（preview）/ 5173（dev） | 单页应用，`/api`、`/uploads` 代理到 3000；**Node.js 仅作为前端 Vite 构建/预览工具与测试脚本运行时，不运行任何后端服务** |
| 主后端 | Java 27，JDK 内置 `com.sun.net.httpserver.HttpServer` + sqlite-jdbc 3.55.0.0 + Gson 2.11.0 + jBCrypt 0.4 + ZXing core/javase 3.5.3 + slf4j | 3000 | **唯一写库服务**，纯 JDK 手写 HTTP 路由与 SQL，负责全部业务逻辑、SQLite 读写、扫码支付编排、汇编模块调用 |
| Python 服务 | Python 3 标准库 `ThreadingHTTPServer` + Pillow | 8001 | `/health`、`/dominant-color?file=`、`/recommend?product_id=&user_id=&limit=` |
| Java 统计服务 | JDK 27 `com.sun.net.httpserver.HttpServer` + sqlite-jdbc 3.55.0.0 + slf4j | 8002 | `/health`、`/stats/overview`、`/stats/credit`，只读方式访问 SQLite |
| 汇编模块 | GNU as x86-64（Intel 语法）`verify.s` + C 外壳 `main.c` + `build.ps1`，产物 `asm/verify.exe`（Win64 ABI：rcx/rdx/r8 传参） | 无（命令行进程，由 Java 主后端以 `ProcessBuilder` 子进程方式调用） | `verify_code` 与 `credit_score` |

- 数据库：SQLite 单文件 `backend/data/market.db`（**10 张表**，原有 9 表 + 新增 `payments` 支付流水表）
- 开发系统：Windows；一键启停脚本 `start-all.ps1` / `stop-all.ps1`（Windows PowerShell 5.1 与 PowerShell 7 均可运行）
- 主后端工程：源码 `backend/src/com/shiguang/*.java`；依赖 jar 位于 `backend/lib/`（gson、jbcrypt、sqlite-jdbc、zxing-core、zxing-javase、slf4j）；编译脚本 `backend/build.ps1`；入口类 `com.shiguang.Main`；种子数据 `com.shiguang.Seed`；编译产物 `backend/out/`（gitignore）。启动：`java -Dfile.encoding=UTF-8 -cp "out;lib/*" com.shiguang.Main`
- 关键配置：`-Dsg.port` / `PORT`、`-Dsg.db` / `SG_DB_FILE`、`-Dsg.upload` / `SG_UPLOAD_DIR`、`-Dsg.jwtSecret` / `JWT_SECRET`、`-Dsg.pyUrl` / `PY_URL`、`-Dsg.javaUrl` / `JAVA_URL`、`-Dsg.asm` / `ASM_EXE`、`PY_PORT`、`-Dport`、`-Ddb.path`、`-Dsg.paymentTtl` / `SG_PAYMENT_TTL_SECONDS`、`-Dsg.publicBaseUrl` / `SG_PUBLIC_BASE_URL`（用于测试隔离和部署调整）
- 主后端与 Python、Java 统计服务之间的 HTTP 调用统一走 JDK `java.net.http.HttpClient`；汇编模块通过 `ProcessBuilder` 以参数数组方式启动子进程，不经 shell。

## 3. 数据库设计（10 张表）

表名：`users`、`categories`、`products`、`product_images`、`favorites`、`messages`、`orders`、`payments`、`browse_logs`、`verify_logs`。

各表核心字段（已对照 `backend/src/com/shiguang/Schema.java` 确认，写作时务必使用下列真实字段名）：
- `users`：id、username（唯一）、password_hash、nickname、avatar、campus、bio、created_at（**没有** contact、credit 列；用户信用分由汇编 `credit_score` 按订单数实时计算，不落库）
- `categories`：id、name、icon、color、sort
- `products`：id、user_id（卖家，外键 → users.id）、category_id（外键 → categories.id）、title、description、price（REAL）、original_price、cond（成色，默认“九成新”）、location（交易地点）、theme_color（Python 提取的主色调）、status（默认 on_sale；另有 reserved / sold）、views、created_at（**没有** seller_id / campus / wants 列）
- `product_images`：id、product_id（外键 → products.id，ON DELETE CASCADE）、url、sort
- `favorites`：user_id、product_id、created_at，联合主键 (user_id, product_id)
- `messages`：id、product_id、user_id、content、created_at
- `orders`：id、product_id、buyer_id、seller_id、price、status（默认 pending_payment；另有 pending / completed / cancelled）、created_at、updated_at
- `payments`：id、order_id（唯一，外键 → orders.id）、provider（`wechat` | `alipay`）、amount（REAL）、status（默认 pending；另有 paid / expired / closed）、qr_token（32 位随机 hex，唯一）、qr_content（`PUBLIC_BASE_URL + "/pay/" + qr_token`）、expires_at（INTEGER，毫秒时间戳）、paid_at、created_at、updated_at
- `browse_logs`：id、user_id、product_id、created_at（推荐算法使用）
- `verify_logs`：id、price、code、created_at（记录 `/api/asm/verify` 的校验码调用）
- 连接参数（`Db.java`）：`busy_timeout = 5000`、`journal_mode = WAL`、`foreign_keys = ON`
- 查询索引共 16 个：idx_products_category、idx_products_status、idx_products_user、idx_products_created、idx_products_status_created、idx_product_images_product_sort、idx_favorites_product、idx_messages_product、idx_orders_buyer、idx_orders_seller、idx_orders_status、idx_orders_product、idx_payments_status_expires、idx_payments_order、idx_browse_logs_user、idx_verify_logs_created

种子数据（`Seed.java` 幂等写入，可重复执行）：8 个分类、4 个演示用户（demo / xiaolin / xiaoyu / xiaozhou，密码均为 `123456`）、14 件商品、17 张商品图（位于 `backend/uploads/seed/`）、7 条收藏、8 条留言、5 笔订单（完成 3 笔，成交额合计 198 元）。看板本地聚合口径：users 4、products 14、onSale 10、orders 5、completedOrders 3、gmv 198、favorites 7、messages 8。
> 注意：运行期数据库 `backend/data/market.db` 里 users 可能显示为 5（联调时注册了测试账号），答辩/写论文统一采用“种子数据 4 个演示用户”的口径即可，不要写“5 个用户”。

## 4. 扫码支付（微信 / 支付宝，限时 5 分钟，演示模拟支付）

### 4.1 定位与边界

- 本机没有真实微信/支付宝商户号与密钥，因此采用**可演示的模拟扫码支付**，不产生任何真实扣款。所有前端支付弹窗、收银台页与支付记录均明确标注“演示环境 · 模拟支付，不会产生真实扣款”；不得写成真实扣款或已接入真实支付渠道。
- 支付方式：`wechat`（微信支付）、`alipay`（支付宝）；下单时可选，缺省 `wechat`，非法值返回 400。
- 二维码：由后端用 ZXing 把 `qr_content`（`/pay/{token}` 收银台地址）编码为 260×260 PNG，返回 data URL；`qr_token` 为 16 字节 `SecureRandom` 生成的 32 位十六进制串，不可猜测。
- 支付时限：默认 300 秒（5 分钟），可用环境变量 `SG_PAYMENT_TTL_SECONDS` / `-Dsg.paymentTtl` 覆写；测试套件用 TTL=2 秒覆盖过期流程。

### 4.2 状态机

- 订单 `orders.status`：`pending_payment`（待支付）→ `pending`（已支付，待买家确认收货）/ `cancelled`（超时或主动取消）；`pending` → `completed`（买家确认收货）/ `cancelled`（取消）。
- 支付流水 `payments.status`：`pending` → `paid`（模拟扫码成功）/ `expired`（超时过期）/ `closed`（主动取消关闭）。
- 商品 `products.status`：`on_sale` → `reserved`（下单锁定）；`reserved` → `on_sale`（超时/取消释放）/ `sold`（确认收货）。
- 超时清理：守护线程每 1 秒调度一次 `expireOverdue()`；每次订单/支付查询前也惰性调用。过期时事务内把 `pending` 支付置 `expired`、对应 `pending_payment` 订单置 `cancelled`、仍为 `reserved` 的商品释放回 `on_sale`。已过期支付再调用模拟支付返回 409“支付二维码已过期，订单已自动取消”。
- 主动取消：`PATCH /api/orders/{id}` `action=cancel`，买家或卖家均可，仅 `pending_payment` 或 `pending` 可取消；`pending` 支付置 `closed`，订单 `cancelled`，商品 `reserved → on_sale`。
- 确认收货：`action=complete`，仅买家，仅 `pending` 可完成；订单 `completed`，商品 `reserved → sold`。旧种子订单无 payments 记录也允许确认收货/取消，订单返回中支付字段为 null。
- 幂等：重复模拟扫码支付返回 200 且 `alreadyPaid:true`，不重复入账。

### 4.3 前端配合

- 商品详情页：立即购买 → 支付方式选择弹窗（微信支付 / 支付宝）→ `POST /api/orders {product_id, pay_method}` → 支付弹窗展示二维码、金额、5 分钟倒计时、“演示环境 · 模拟支付”提示、“模拟扫码支付”按钮（调 `POST /api/payments/{token}/mock-pay`）、“我已完成支付，查看订单”。倒计时到 0 自动显示已过期并提示订单已取消。
- 收银台路由 `/pay/:token`（`PayView.vue`）：二维码扫码打开后的模拟收银台页，轮询/展示支付状态，点击“模拟扫码支付”完成支付，成功后显示订单待确认收货与“去个人中心”。
- 个人中心“我买到的/我卖出的”：`pending_payment` 显示“待支付”，待支付订单展示倒计时与“继续支付/去支付”按钮（凭 `payment_qr_token` 恢复支付弹窗或跳转收银台）；`paid` 后 `pending` 显示“待确认收货”；超时刷新显示 `cancelled` 与支付已过期。

## 5. 后端接口清单（Java 主后端 3000）

- 认证：`POST /api/auth/register`、`POST /api/auth/login`、`GET /api/auth/me`、`PUT /api/auth/me`
- 商品：`GET /api/products`（参数 keyword / category / sort / page / pageSize / status / seller）、`GET /api/products/:id`、`POST /api/products`（multipart，images ≤ 6 张，后端自带无第三方依赖的 multipart 解析器）、`PATCH /api/products/:id/status`、`DELETE /api/products/:id`（有任意订单记录返回 409）
- 收藏：`POST /api/products/:id/favorite`、`GET /api/favorites`
- 留言：`GET /api/products/:id/messages`、`POST /api/products/:id/messages`
- 推荐：`GET /api/products/:id/similar`（优先调用 Python `/recommend`，失败自动回退 SQL 兜底；返回 `source=python-recommend`）
- 订单：`POST /api/orders`（body `product_id`、`pay_method?`；返回 201 `{order: ORDER_VIEW, payment: PAYMENT_VIEW}`）、`GET /api/orders?role=buyer|seller`、`PATCH /api/orders/{id}`（`action=complete|cancel`）
- 支付：`GET /api/payments/{token}`（公开，凭不可猜 token；返回 `payment, order, product, seller`）、`POST /api/payments/{token}/mock-pay`（公开；返回 `payment, order, alreadyPaid`）
- 汇编验证：`GET /api/asm/verify?price=199` → `SG-7869`；`GET /api/asm/credit?completed=&cancelled=&listed=` → 例如 3/1/5 → `117`
- 系统：`GET /api/health`、`GET /api/categories`、`GET /api/services/status`（返回 `{backend:"online", python:"online|offline", java:"online|offline", asm:"ready|missing"}`）、`GET /api/dashboard/overview`
- 静态：`/uploads/**` 由主后端静态托管
- 统一响应约定：JSON；鉴权用 `Authorization: Bearer <JWT>`（HS256，后端用 `javax.crypto.Mac` 手写签发与校验，有效期 7 天）；口令以 jBCrypt（gensalt(10)）哈希存储；上传限制 JPG/PNG/WEBP 等 image/*、单张 ≤ 5MB、最多 6 张
- 安全响应头：`X-Content-Type-Options: nosniff`、`X-Frame-Options: SAMEORIGIN`、`Referrer-Policy`、`/api` 路径 `Cache-Control: no-store`
- 订单视图 ORDER_VIEW 在旧字段（id, product_id, buyer_id, seller_id, price, status, created_at, updated_at, product_title, product_status, theme_color, cover, buyer_nickname, seller_nickname）基础上追加：pay_method、payment_status、payment_provider、payment_qr_token、payment_expires_at、payment_paid_at、remaining_seconds。
- 支付视图 PAYMENT_VIEW：id, order_id, provider, provider_name（微信支付/支付宝）, amount, status, qr_token, qr_content, qr_data_url（仅 pending 生成）, expires_at, remaining_seconds, paid_at, created_at, `simulated:true`, `notice:"演示环境 · 模拟支付，不会产生真实扣款"`。

## 6. Python 服务（8001）

- 文件：`py-service/service.py`（295 行）、`requirements.txt`（Pillow）、`README.md`
- 路由：`GET /health`、`GET /dominant-color?file=seed/p01-a.jpg`、`GET /recommend?product_id=1&user_id=&limit=6`；支持 HEAD / OPTIONS
- 主色调算法：Pillow 打开图片 → 缩略 → 量化统计主色，返回十六进制色值（如 `#B79773`，并发结果用 LRU 缓存）
- 推荐算法：基于同分类 + 价格相近 + 浏览日志的加权打分，返回含 `reason` 与 `score` 的推荐列表（limit 钳制 1–12）
- 安全：realpath + commonpath 防目录穿越；扩展名白名单；非法参数返回 400

## 7. Java 统计服务（8002）

- 文件：`java-service/src/StatsServer.java`、`build.ps1`、`README.md`
- 路由：`GET /health`、`GET /stats/overview`、`GET /stats/credit`；支持 OPTIONS，其他方法 405、未知路径 404
- 访问 SQLite 采用 sqlite-jdbc 只读连接（失败回退普通连接）；聚合 SQL 合并为少量查询，使用 PreparedStatement；JSON 转义与 `Locale.ROOT`
- 信用榜口径与汇编 `credit_score` 一致：周阿澈 114、林小满 110、余小鱼 102

## 8. x86-64 汇编模块（`asm/`）

- 文件：`verify.s`（GNU as，Intel 语法）、`main.c`（命令行外壳）、`build.ps1`（`-O2 -Wall -Wextra -Werror`）、`README.md`、产物 `verify.exe`（PE32+ x86-64，已加入 .gitignore，新克隆需跑一次 `asm/build.ps1`，gcc 需 w64devkit）
- 调用约定：Microsoft x64 ABI，rcx / rdx / r8 传参，rcx 返回
- `verify_code(uint32_t cents)`：先 `x = cents × 0x9E3779B1`，再执行 MurmurHash3 fmix32 三轮混淆（`x ^= x >> 13; x *= 0x85EBCA6B; x ^= x >> 16; x *= 0xC2B2AE35; x ^= x >> 15`），取 `raw % 10000` 左补零 4 位，输出 `SG-XXXX`。基准向量：199 元（19900 分）→ `SG-7869`（raw = 3039987869）
- `credit_score(completed, cancelled, listed) = clamp(100 + 5×completed − 3×cancelled + listed, 0, 150)`。基准：`--credit 3 1 5` → 117；`--credit 0 100 0` → 0；`--credit 100 0 100` → 150
- CLI：`verify.exe --price 199`、`verify.exe --credit 3 1 5`；无参数输出 usage JSON、退出码 0；非法参数把错误 JSON 写入 stderr 并以非零码退出
- 自检：启动后校验 PE32+ x86-64 头，并跑基准向量与边界自检
- 说明：项目明确采用**现代 x86-64 汇编**，不使用 8086/DOS 16 位汇编

## 9. 前端（`frontend/`，18 个受控源文件，约 2166 行）

- 目录：`src/main.js`、`router/index.js`、`api/http.js`、`stores/user.js`、`components/NavBar.vue`、`components/ProductCard.vue`、`components/PaymentDialog.vue`、`components/SiteFooter.vue`、`views/HomeView.vue`、`MarketView.vue`、`ProductDetailView.vue`、`PayView.vue`、`PublishView.vue`、`LoginView.vue`、`ProfileView.vue`、`DashboardView.vue`、`index.html`、`vite.config.js`
- 路由：`/`（首页）、`/market`（逛市场）、`/product/:id`（商品详情）、`/pay/:token`（扫码收银台）、`/publish`（发布闲置，需登录）、`/login`（登录注册）、`/me`（个人中心，需登录）、`/dashboard`（数据看板）、404 兜底
- 图标：Element Plus 图标 26 个具名注册（不再全量注册）
- 构建产物（`npx vite build`）：主入口 JS 由 1.26 MB 降至 **11.29 KB**；拆包后 vendor 约 195 KB、echarts chunk 约 520 KB、element chunk 约 949 KB；入口文件名带 hash（如 `index-eob2_x-3.js`）
- 各页面要点见下文“功能模块”。

## 10. 功能模块（章节写作可引用的功能事实）

1. **首页**：轮播 Banner（3 张校园/数码/毕业季主题图）、平台数据概览、8 大分类入口、热门好物、最新上架；加载骨架屏、接口局部降级。
2. **逛市场**：关键词防抖搜索、分类筛选、价格/热度排序、分页；竞态保护（丢弃过期请求结果）；筛选条件与 URL 同步，返回时恢复滚动位置（savedPosition）。
3. **商品详情**：多图轮播缩略图（支持键盘左右切换）、成色/交易地点/浏览数、Python 提取的主色调标签（theme_color）、x86-64 价格校验码（`verify_code`，SG-XXXX）、收藏、留言列表与发表、立即购买（选支付方式 → 二维码支付弹窗）、猜你喜欢（Python 推荐 + SQL 兜底）、错误态重试、防重复下单。注意：商品表字段为 cond（成色）、location（交易地点）、views（浏览数），**没有** wants（想要数）。
4. **发布闲置**：最多 6 张图、单张 ≤5MB、分类 / 成色 / 价格 / 原价 / 交易地点 / 描述；发布防重提交 + 60s 超时；失败保留表单内容；发布成功调用主色调提取。
5. **个人中心**：我的发布 / 我买到的 / 我卖出的 / 我的收藏 四个 Tab；资料编辑弹窗（对应 users 表的 nickname、campus、bio、avatar 字段）；可上架/下架/删除自己的商品（有订单记录时删除返回 409 并提示）；待支付订单展示倒计时与继续支付入口。
6. **数据看板**：6 个指标卡（用户数、商品数、在售数、订单数、完成订单、成交额 GMV）、近 7 日订单与成交额折线、分类分布饼图、价格区间柱状图、卖家信用榜、ECharts 按需引入 + ResizeObserver 自适应 + 加载失败重试与占位；服务状态胶囊为 backend（Java 主后端）、python、java（Java 统计服务）、asm 四项。
7. **登录注册**：JWT 登录、注册、演示账号一键填入（demo / 123456）；redirect 参数白名单校验防开放重定向。

## 11. 12-27 多智能体协同优化（10 个子智能体 + 1 个总智能体，真实过程，可写入第 8 章）

| # | 方向 | 主要优化内容 |
|---|---|---|
| 1 | 后端核心认证 | 16 个查询索引 + busy_timeout；安全头 / no-store / 统一错误 / 优雅退出；JWT payload 校验；注册事务化；`/api/auth/me` 统计合并单条 SQL；jBCrypt cost 常量 |
| 2 | 商品与种子 | LIKE 转义与参数校验；发布 / 删除事务化，失败清理临时文件；删除清理关联数据与用户上传图（保护 seed；有订单记录返回 409）；种子写入整体事务化、可重复执行 |
| 3 | 订单与系统路由 | 下单条件更新 + 事务防超卖；订单状态流转一致性校验；`/api/asm/verify` 价格范围校验、5 秒超时；新增 `GET /api/asm/credit`；看板结构兼容；扫码支付编排与过期调度 |
| 4 | Python 服务 | realpath + commonpath 防目录穿越；扩展名白名单；主色调 LRU 缓存；非法参数 400、limit 钳制 1–12；HEAD / OPTIONS；优雅退出 |
| 5 | Java 统计服务 | 聚合 SQL 合并；PreparedStatement；只读连接回退；JSON 转义 + Locale.ROOT；OPTIONS / 405 / 404；支持 `SG_DB_FILE`；新增 `/stats/credit` |
| 6 | x86-64 汇编 | 严格参数校验（错误走 stderr + 非零退出）；PE32+ x86-64 头校验与基准/边界自检；`build.ps1` 开启 `-O2 -Wall -Wextra -Werror` |
| 7 | 前端基础 | 26 个图标具名注册；manualChunks 拆包；404 兜底路由与 savedPosition；localStorage JSON 容错；移动端导航；focus-visible / reduced-motion |
| 8 | 前端页面 A | 首页 / 市场 / 详情：局部降级 + 骨架屏；防抖搜索、竞态保护、滚动到结果区；详情骨架 / 错误态 / 图片兜底 / 缩略图键盘操作 / 防重复下单 |
| 9 | 前端页面 B | 发布 / 登录 / 个人中心 / 看板：发布防重 + 60s 超时 + 失败保留表单；redirect 安全校验；补齐资料编辑弹窗；支付弹窗与收银台页；ECharts 按需引入 + ResizeObserver + 重试占位 |
| 10 | 测试套件 | 新建 `tests/`：`smoke-api.mjs`（API 冒烟）、`test-payment.mjs`（扫码支付专项）、`test-py.py`（Python unittest）、`test-asm.ps1`（汇编自检）、`run-all.ps1`（一键全链路，自建临时库与独立端口，finally 清理进程）、`tests/README.md` |

总智能体另外完成：主后端 `Config.java` 增加 `SG_DB_FILE` / `SG_UPLOAD_DIR` 覆盖；重写同步 `README.md`（环境变量表、优化亮点、自动化测试章节、新接口、目录结构、模块文档索引）；新增 `.editorconfig`；`.gitignore` 补充 `__pycache__/`、`*.pyc`；`tests/run-all.ps1` 改用 `pwsh -NoProfile`；重建 `frontend/dist`、`java-service/out/StatsServer.class`、`asm/verify.exe`。

## 12. 自动化测试结果（`tests/run-all.ps1`，临时库副本 + 端口 3199/8199/8299）

- API 冒烟 `smoke-api.mjs`：**49 PASS / 0 FAIL / 1 SKIP**（SKIP 项为“买自己商品应返回 400”，因 demo 账号在种子数据中没有自有商品，属数据条件不满足，不是缺陷）
- 扫码支付专项 `test-payment.mjs`：**50 PASS / 0 FAIL**（微信/支付宝两种方式下单、公开查询支付详情、mock-pay 成功与重复支付幂等、取消关闭支付、TTL 过期与过期后再支付 409、非法 pay_method 400、并发重复下单 409）
- Python 单元测试 `test-py.py`：**11 项 OK**
- 汇编自检 `test-asm.ps1`：**5 PASS / 0 FAIL**
- 合计 **115 项**（49 + 50 + 11 + 5）；汇总脚本退出码 0；跑完端口无残留；前端 `npx vite build` 通过；主后端 `javac` 编译通过、Python `py_compile` 通过、汇编 `gcc` 编译通过
- 过期测试口径：`run-all.ps1` 以 `-Dsg.paymentTtl=2`（TTL=2 秒）启动主后端，`test-payment.mjs` 过期用例等待约 3.2 秒让待支付订单自然过期；本地默认 300 秒 TTL 下不要直接跑过期用例。
- 全栈联调（`start-all.ps1` 启动）：Python 8001、Java 统计 8002、Java 主后端 3000、Web 4173 全部 healthy；`/api/services/status` → `{backend:online, python:online, java:online, asm:ready}`；`/`、`/market`、`/product/1`、`/dashboard`、`/login`、`/me`、`/publish`、`/pay/:token` 均返回 200；`/uploads/seed/p01-a.jpg` 200 且 73454 字节；`/api/products/1/similar` 返回 `source=python-recommend` 6 条；`/api/asm/verify?price=199` → `SG-7869`；`/api/asm/credit?...` → `117`；`/api/dashboard/overview` 的 `java.service=shiguang-java-service`；信用榜 周阿澈 114 / 林小满 110 / 余小鱼 102。

## 13. 启动脚本与环境兼容（`start-all.ps1` / `stop-all.ps1`）

- `start-all.ps1`：依次启动 Python(8001)、Java 统计(8002)、Java 主后端(3000)、Vite preview(4173)；等待各服务健康检查通过；PID 写入 `.run/*.pid`，日志写入 `.run/*.log`。**不再启动任何 Node 后端服务**；Node 仅用于前端 Vite build/preview。
- 2026-12-28 增强：优先选择 `import PIL` 成功的 Python，缺失时自动 `pip install -r py-service/requirements.txt`，再失败报错退出；Java 侧定位 `java.exe` 与 `javac.exe`，主后端源码新于 class 时由 `backend/build.ps1` 用 javac 重新编译；首次无库运行 `com.shiguang.Seed` 写入演示数据。
- `stop-all.ps1`：读取 `.run/*.pid` 结束进程并清理 pid 文件；实测停止后 3000/8001/8002/4173 端口均无监听。
- 已知事项：以管道方式调用 `start-all.ps1` 时父进程会等到子服务停止才返回（子进程继承句柄，非脚本缺陷）；`asm/verify.exe` 偶发被安全软件扫描导致约 4 秒启动延迟，后端调用超时已放宽到 5 秒。

## 14. 不足与展望（结论章可引用，避免空话，要具体）

1. 扫码支付为**演示模拟流程**（本机无真实商户号与密钥，未接入真实微信/支付宝渠道），界面已明确“模拟支付，不会产生真实扣款”；后续可接入真实支付渠道并补充订单凭证；
2. 图片存本地 `backend/uploads/`，未接对象存储与 CDN；
3. Element Plus 仍为全量注册（element chunk 约 949 KB），可进一步按需引入；
4. SQLite 在高并发写入下能力有限，可平滑迁移到 MySQL/PostgreSQL（当前 SQL 较标准，Java 端已使用 PreparedStatement）；
5. 实时沟通为留言板，可升级为 WebSocket 即时通讯；
6. 推荐算法为规则加权，可引入协同过滤或向量召回；
7. 部分冒烟用例受测试夹具限制（1 项 SKIP），可补充多账号夹具；
8. 部署为单机 Windows 脚本启动，后续可用 Docker 容器化。

## 15. 常见术语中英文（首次出现给中文+英文，后文统一用中文）

- 前后端分离（Frontend-Backend Separation）
- 单页应用（Single Page Application，SPA）
- 表述性状态转移（Representational State Transfer，REST）
- 令牌（JSON Web Token，JWT）
- 对象关系映射（不涉及，项目手写 SQL）
- 跨域资源共享（Cross-Origin Resource Sharing，CORS）
- 应用程序二进制接口（Application Binary Interface，ABI）
- 信用分值（credit_score）

## 16. 可引用文献来源（真实、可核验，正文引用用 [n] 对应，编号与正文参考文献表保持一致）

1. 王珊，萨师煊. 数据库系统概论（第 5 版）[M]. 北京：高等教育出版社，2014.
2. SQLite 官方文档：https://www.sqlite.org/docs.html
3. Vue.js 官方文档：https://cn.vuejs.org/guide/introduction.html
4. Node.js 官方文档：https://nodejs.org/docs/latest/api/ （仅作前端 Vite 构建/预览与测试脚本运行时）
5. Gson 官方仓库：https://github.com/google/gson
6. Python 官方文档：https://docs.python.org/zh-cn/3/
7. Pillow 官方文档：https://pillow.readthedocs.io/en/stable/
8. Java Platform SE 27 API（HttpServer）：https://docs.oracle.com/en/java/javase/27/docs/api/jdk.httpserver/com/sun/net/httpserver/HttpServer.html
9. sqlite-jdbc 文档：https://github.com/xerial/sqlite-jdbc
10. GNU as 官方手册：https://sourceware.org/binutils/docs/as/
11. Microsoft x64 calling convention：https://learn.microsoft.com/en-us/cpp/build/x64-calling-convention
12. MurmurHash3 参考实现：https://github.com/aappleby/smurmurhash/wiki/MurmurHash3
13. Vite 官方文档：https://cn.vitejs.dev/guide/
14. Vue Router 官方文档：https://router.vuejs.org/zh/
15. Pinia 官方文档：https://pinia.vuejs.org/zh/
16. Element Plus 官方文档：https://element-plus.org/zh-CN/
17. Apache ECharts 官方文档：https://echarts.apache.org/zh/index.html
18. ZXing 二维码库：https://github.com/zxing/zxing
19. SQLite 事务文档：https://www.sqlite.org/lang_transaction.html
20. jBCrypt 文档：https://github.com/jbcrypt/jbcrypt
21. Java Platform SE 27 API（HttpClient）：https://docs.oracle.com/en/java/javase/27/docs/api/java/net/http/HttpClient.html
22. SQLite 事务文档：https://www.sqlite.org/lang_transaction.html
23. Intel 64 and IA-32 Architectures Software Developer's Manual：https://www.intel.com/content/www/us/en/developer/articles/technical/intel-sdm.html
24. MDN Web Docs：https://developer.mozilla.org/zh-CN/
