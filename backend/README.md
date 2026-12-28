# backend/ · Java 主后端（端口 3000）

拾光集市的主后端，**唯一写库服务**：认证、商品、收藏、留言、订单、支付、上传、看板聚合、汇编调用全部在这里。技术上是纯 JDK `com.sun.net.httpserver.HttpServer`，不依赖 Spring / Maven，编译只需要 `javac`。

> 说明：旧 Node/Express 实现已彻底删除，`backend/` 下现在只保留 `src/com/shiguang/` 的 Java 主后端源码。

## 目录结构

```
backend/
├─ src/com/shiguang/        Java 源码（包名 com.shiguang）
├─ lib/                     依赖 jar（见下表）
├─ data/                    SQLite 数据库（market.db + -wal/-shm）
├─ uploads/                 上传图片目录（seed/ 为种子图，受保护不可删）
├─ out/                     javac 编译产物（gitignore，首次 build 后生成）
└─ build.ps1                编译脚本
```

### 源码分组

| 分组 | 文件 | 职责 |
| --- | --- | --- |
| 启动与配置 | `Main.java`、`Config.java`、`Seed.java` | 入口、线程池、优雅退出；全局配置读取；种子数据导入（4 用户 / 14 商品 / 17 图 / 7 收藏 / 8 留言 / 5 订单） |
| HTTP 基础 | `Req.java`、`Res.java`、`Router.java`、`ApiException.java`、`Json.java`、`Multipart.java` | 请求/响应封装、路由分发、业务异常转状态码、JSON 读写、无第三方依赖的 multipart 解析器 |
| 数据访问 | `Db.java`、`Schema.java` | 线程内复用连接、事务提交/回滚、PreparedStatement 绑定；10 张表与索引的 DDL |
| 认证 | `Auth.java`、`AuthRoutes.java` | JWT（HS256，7 天有效期）签发/校验、jBCrypt 密码哈希；注册/登录/读取与修改资料接口 |
| 商品与收藏 | `ProductRoutes.java` | 商品列表/详情/发布/改状态/删除、收藏、留言、相似推荐（Python，失败 SQL 兜底） |
| 订单与支付 | `OrderRoutes.java`、`PaymentService.java` | 下单、订单列表、完成/取消；支付单视图组装、二维码生成、过期调度、模拟支付 |
| 系统与看板 | `SystemRoutes.java` | 健康检查、分类、辅助服务状态、汇编校验码/信用分、看板概览聚合 |

## 依赖 jar 清单（`lib/`）

| jar | 用途 |
| --- | --- |
| `sqlite-jdbc-3.55.0.0.jar` | SQLite JDBC 驱动，直连 `data/market.db` |
| `gson-2.11.0.jar` | JSON 请求/响应序列化与反序列化 |
| `jbcrypt-0.4.jar` | BCrypt 密码哈希（`gensalt(10)`） |
| `zxing-core-3.5.3.jar`、`zxing-javase-3.5.3.jar` | 生成支付二维码（QR_CODE，260×260，PNG data URL） |
| `slf4j-api-2.0.16.jar`、`slf4j-nop-2.0.16.jar` | 日志门面 + nop 实现（不实际输出日志） |

## 构建与运行

### 编译（项目根目录或 backend 目录均可）

```powershell
powershell -ExecutionPolicy Bypass -File .\backend\build.ps1
# 等价于：javac -encoding UTF-8 -cp "lib/*" -d out <src 下全部 .java>
```

`build.ps1` 会按顺序查找 javac：`-Javac` 参数 > 环境变量 `SHIGUANG_JAVAC` > 本机 `~/.jdks/openjdk-27` > PATH 中的 `javac.exe`；编译结束校验 `out/com/shiguang/Main.class` 存在。

### 单独运行

```powershell
cd backend
java -Dfile.encoding=UTF-8 -cp "out;lib/*" com.shiguang.Main
```

首次没有数据库时先跑种子数据：

```powershell
java -Dfile.encoding=UTF-8 -cp "out;lib/*" com.shiguang.Seed
```

正常一键启动由项目根的 `start-all.ps1` 完成：编译主后端 → 首次无库跑 `Seed` → 启动 `com.shiguang.Main`（3000）。

## 配置项

优先级：JVM `-D` 系统属性 > 环境变量 > 默认值。

| 配置项 | 环境变量 | JVM 参数 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| 端口 | `PORT` | `-Dsg.port=` | `3000` | 1–65535 |
| 数据库文件 | `SG_DB_FILE` | `-Dsg.db=` | `data/market.db`（候选 `backend/data/market.db`） | SQLite 文件路径 |
| 上传目录 | `SG_UPLOAD_DIR` | `-Dsg.upload=` | `uploads`（候选 `backend/uploads`） | 商品图片目录 |
| 项目根 | `SG_PROJECT_ROOT` | `-Dsg.root=` | 自动向上查找 | 定位 `asm/verify.exe` 等资源 |
| Python 地址 | `PY_URL` | `-Dsg.pyUrl=` | `http://127.0.0.1:8001` | 主色调 / 推荐服务 |
| Java 统计地址 | `JAVA_URL` | `-Dsg.javaUrl=` | `http://127.0.0.1:8002` | 只读统计服务 |
| JWT 密钥 | `JWT_SECRET` | `-Dsg.jwtSecret=` | 开发兜底默认值 | HS256 签名密钥 |
| 支付 TTL | `SG_PAYMENT_TTL_SECONDS` | `-Dsg.paymentTtl=` | `300`（5 分钟） | 1–86400 秒 |
| 对外基址 | `SG_PUBLIC_BASE_URL` | `-Dsg.publicBaseUrl=` | `http://127.0.0.1:4173` | 二维码内容前缀，拼成 `<base>/pay/<token>` |
| 汇编程序 | `ASM_EXE` | `-Dsg.asm=` | `asm/verify.exe` | 命令行进程路径 |

## 接口分组

### 认证 `/api/auth`
- `POST /api/auth/register`：注册（用户名 `^[a-zA-Z0-9_]{3,20}$`，密码 6–72，昵称/校区 ≤24；重名 409）→ `201 {token, user}`。
- `POST /api/auth/login`：登录（凭据错误 401）→ `200 {token, user}`。
- `GET /api/auth/me`：需登录，返回 `{user, stats}`（listed / onSale / bought / sold / favorites）。
- `PUT /api/auth/me`：修改 nickname / campus / bio / avatar，长度校验失败 400。

### 商品 `/api/products`
- `GET /api/products`：`keyword / category / sort / page / pageSize / seller / status`；`status` 默认 `on_sale`，允许 `all / on_sale / reserved / sold`；分页页码 ≥1、pageSize ≤50。
- `GET /api/products/{id}`：浏览 +1，登录用户写 `browse_logs`。
- `POST /api/products`：multipart，标题 2–40、描述 ≤800、价格 (0, 1000000]、至少 1 张图、最多 6 张、单张 ≤5MB、仅 `image/*`；失败清理已写文件。
- `PATCH /api/products/{id}/status`：仅主人，`on_sale|sold`；`reserved` 状态拒绝 409。
- `DELETE /api/products/{id}`：仅主人；存在任意订单记录返回 409；事务清理关联数据与非 seed 上传文件。
- `POST /api/products/{id}/favorite`：切换收藏。
- `GET/POST /api/products/{id}/messages`：留言列表 / 发表（trim 后 1–300 字）。
- `GET /api/products/{id}/similar`：调 Python `/recommend`（4000ms 超时）；失败 SQL 同类目兜底。
- `GET /api/favorites`：我的收藏。

### 订单与支付 `/api/orders`、`/api/payments`
- `POST /api/orders`：需登录；`{product_id, pay_method?}`（缺省 `wechat`，非法 400）；不能买自己的（400）；商品不存在 404；非在售 409。事务内锁定商品 `reserved` + 建 `pending_payment` 订单 + 写 `payments` → `201 {order, payment}`。
- `GET /api/orders?role=buyer|seller`：先执行过期清理；按 `o.id DESC` 返回 `{list, role}`。
- `PATCH /api/orders/{id}`：`{action: complete|cancel}`；先过期清理；按状态机校验；错误 403/404/409。
- `GET /api/payments/{token}`：公开，凭不可猜 token；返回 `{payment, order, product, seller}`。
- `POST /api/payments/{token}/mock-pay`：公开；已支付幂等返回 `alreadyPaid:true`；`expired` → 409「支付二维码已过期，订单已自动取消」；`closed` → 409「订单已取消，支付已关闭」；`pending` → 事务置 `paid`、订单转 `pending`。

### 系统 `/api`
- `GET /api/health`：`{ok:true, service:"shiguang-java-backend", time:ISO}`。
- `GET /api/categories`：分类列表（按 sort, id）。
- `GET /api/services/status`：`{backend, python, java, asm}`，Python/Java 1500ms 超时探测。
- `GET /api/asm/verify?price=`：价格范围 (0, 10000000]，分 ≤4294967295；`ProcessBuilder` 调 `verify.exe`（5s 超时，不经 shell），成功写 `verify_logs`。
- `GET /api/asm/credit?completed=&cancelled=&listed=`：均为 0..1000000 整数。
- `GET /api/dashboard/overview`：本地 SQL 聚合 `local`（users / products / onSale / orders / completedOrders / gmv / favorites / messages / verifyCalls / pendingPayments），请求 `JAVA_URL/stats/overview`（2500ms）成功放 `java`，失败 `java:null`。

### 上传与静态
- `/uploads/**` 由 `Main` 托管 `Config.UPLOAD_DIR`；仅 GET/HEAD；路径规范化防穿越。
- 上传文件命名 `时间戳-6位随机.扩展名`（扩展名小写，默认 `.jpg`）；`seed/` 下文件禁止删除。

## 支付状态机（演示环境 · 模拟支付，不产生真实扣款）

```
payments:  pending ──▶ paid
                ├──▶ expired（5 分钟超时，调度器每 1 秒清理 + 查询前惰性清理）
                └──▶ closed（主动取消订单时关闭）

orders:    pending_payment ──▶ pending（模拟支付成功，待买家确认收货）
                       └──▶ cancelled（超时或主动取消）
           pending ──▶ completed（买家确认收货）
                   └──▶ cancelled（卖家/买家取消）

products:  on_sale ──▶ reserved（下单锁定）
           reserved ──▶ on_sale（超时/取消释放，带 reserved 条件避免误改）
                     └──▶ sold（确认收货）
```

- 支付单 `expires_at = 当前毫秒时间戳 + TTL × 1000`；`qr_token` 为 16 字节 SecureRandom 生成的 32 位 hex；二维码内容 = `PUBLIC_BASE_URL + "/pay/" + qr_token`。
- 二维码 PNG data URL 仅在 `pending` 状态生成；其余状态 `qr_data_url` 为 null。
- 旧种子订单为 `pending` 且无 payments 记录，仍可确认收货/取消；订单视图中支付字段为 null。
- **本项目没有接入真实微信/支付宝商户**：所有支付流程为本地模拟，`PAYMENT_VIEW` 带 `simulated:true` 与提示「演示环境 · 模拟支付，不会产生真实扣款」。

## 数据库（10 张表）

| 表 | 说明 |
| --- | --- |
| `users` | 用户：用户名唯一、jBCrypt 密码哈希、昵称/头像/校区/简介 |
| `categories` | 8 大分类：名称、图标、颜色、排序 |
| `products` | 商品：卖家、分类、标题、描述、价格、原价、成色、地点、主色调、状态、浏览数 |
| `product_images` | 商品图片（product_id 外键，级联删除） |
| `favorites` | 收藏（user_id + product_id 联合主键） |
| `messages` | 商品留言 |
| `orders` | 订单：商品、买家、卖家、成交价、状态、时间戳 |
| `payments` | 支付流水：订单唯一、provider（wechat/alipay）、金额、状态、qr_token、qr_content、过期时间、支付时间 |
| `browse_logs` | 浏览记录 |
| `verify_logs` | 汇编校验码调用记录（价格、校验码、时间） |

连接 PRAGMA：`journal_mode=WAL`、`busy_timeout=5000`、`foreign_keys=ON`。

## 与旧版 Node 实现的行为兼容说明

- 字段口径、HTTP 状态码、中文错误提示、事务边界、文件清理规则与旧 Node/Express 版保持一致（旧版源码已删除，当前只保留 Java 实现）。
- 鉴权：JWT 仍为 HS256、7 天有效期；密码仍走 BCrypt，新旧凭据可互相校验。
- 接口路径、请求参数、返回结构对齐 `docs/java-backend-contract.md`；前端无需改动即可对接。
- 旧版使用的 `better-sqlite3`、`jsonwebtoken`、`bcryptjs`、`multer`、Express 中间件在 Java 版中分别替换为 sqlite-jdbc + 手写 JWT、jBCrypt、内置 multipart 解析器、JDK HttpServer。
