# 拾光集市 · 校园二手闲置交易平台

> 课程设计 · 中型全栈项目 —— 前后端独立部署、通过 HTTP 接口互相联系，融合 **Java 主后端 + Python + x86-64 汇编 + SQLite**，Node.js 只作为前端 Vite 构建/预览工具。

![首页](docs/images/01-home.jpg)

## 项目简介

「拾光集市」是一个面向高校学生的二手闲置交易平台：同学可以发布闲置、按分类/关键词/价格筛选、收藏、留言咨询、下单预订，卖家可以确认成交或取消；平台提供数据看板、Python 智能推荐与图像取色、Java 统计服务，以及 x86-64 原生汇编实现的「价格防篡改校验码」与「卖家信用分」。

下单后走 **微信支付 / 支付宝扫码支付** 的演示流程：后端生成 5 分钟有效的支付二维码，扫码后由「模拟扫码支付」按钮标记支付成功。

> ⚠️ **演示环境 · 模拟支付，不会产生真实扣款**。本机没有真实微信/支付宝商户号与密钥，二维码与支付回调均为本地模拟，不会对接真实商户、不发生真实资金交易。

## 功能一览

| 模块 | 功能 |
| --- | --- |
| 首页 | 轮播 Banner、平台数据概览、8 大分类入口、热门好物、最新上架（局部降级 + 加载骨架） |
| 逛市场 | 关键词防抖搜索（Enter/按钮立即搜）、分类筛选、价格/热度排序、分页、请求竞态保护、URL 同步 |
| 商品详情 | 多图轮播 + 缩略图键盘操作、主色调标签（Python 提取）、x86-64 价格校验码、收藏、留言板、立即购买、猜你喜欢（Python 推荐）、错误态与重试 |
| 支付下单 | 选择微信支付 / 支付宝 → 生成 5 分钟有效二维码（ZXing 生成 PNG data URL）→ 演示环境模拟扫码支付；超时自动取消订单并把商品释放回 `on_sale` |
| 发布闲置 | 多图上传（最多 6 张 / 单张 ≤5MB）、分类/成色/价格/原价/交易地点、发布进度与失败保留表单、发布后自动提取封面主色调 |
| 个人中心 | 我的发布（改状态、删除）、我买到的、我卖出的（确认完成/取消）、我的收藏、**资料编辑**（昵称/校区/简介）；待支付订单显示倒计时并可继续支付 |
| 数据看板 | 6 项指标卡、近 7 日订单与成交额趋势、分类分布、价格区间、卖家信用榜（Java 计算）、原始汇总；ECharts 按需引入 + ResizeObserver 自适应 |
| 登录注册 | JWT（HS256）鉴权，注册 / 登录 / 演示账号一键填入，站内 redirect 安全校验 |

## 系统架构

```
┌──────────────────────────────────────────────────────┐
│  前端  Vue 3 + Vite + Element Plus + ECharts + Pinia   │
│  开发 5173 / 预览 4173（Node 仅跑 vite build / preview）│
└───────────────────────┬──────────────────────────────┘
                        │  /api  /uploads  (HTTP 代理，默认 127.0.0.1:3000)
┌───────────────────────▼──────────────────────────────┐
│  Java 主后端  纯 JDK HttpServer（端口 3000）           │
│  sqlite-jdbc + Gson + jBCrypt + ZXing                 │
│  ★ 唯一写库服务：认证 / 商品 / 收藏 / 留言 / 订单 /     │
│    支付 / 上传 / 汇总 / 汇编调用 / 看板聚合            │
└───────┬───────────────┬───────────────┬───────────────┘
        │ HTTP          │ HTTP          │ ProcessBuilder（命令行进程）
┌───────▼──────┐ ┌──────▼───────┐ ┌──────▼──────────┐
│ Python 服务  │ │ Java 统计服务 │ │ 汇编校验模块     │
│ 8001         │ │ 8002          │ │ asm/verify.exe  │
│ Pillow 取色  │ │ HttpServer +  │ │ x86-64 原生 PE  │
│ 推荐算法     │ │ sqlite-jdbc   │ │ 校验码 / 信用分  │
└──────────────┘ └───────────────┘ └─────────────────┘
                        │ 只读直连同一个 SQLite 文件
┌───────────────────────▼──────────────────────────────┐
│ SQLite 数据库  backend/data/market.db（10 张表）        │
└──────────────────────────────────────────────────────┘
```

- **前后端彻底分离**：前端是独立的 Vue 3 SPA（`frontend/`），只通过 `/api` 接口与后端通信；后端是独立的 Java 服务（`backend/`），可单独编译、单独部署、单独测试。
- **多服务协作**：Java 主后端是总入口，负责写库与聚合；Python 服务只读数据库做图像与推荐计算；Java 统计服务用 JDBC 以只读模式直连同一个 SQLite 文件输出统计结果；x86-64 汇编程序以命令行进程方式被 Java 主后端调用。
- **统一契约**：所有接口统一返回 JSON `{ message }` 错误结构；鉴权使用 `Authorization: Bearer <JWT>`；图片通过 `/uploads/...` 静态访问。
- **Node.js 不再跑任何后端服务**，只在前端 `vite build` / `vite preview` 时使用。

## 技术栈

| 层 | 技术 |
| --- | --- |
| 前端 | Vue 3 (`<script setup>`)、Vue Router、Pinia、Element Plus、ECharts（按需引入）、Axios、Vite 6 |
| Java 主后端 | JDK 17+（本机 JDK 27），纯 JDK `com.sun.net.httpserver.HttpServer`；sqlite-jdbc 3.55.0.0、Gson 2.11.0、jBCrypt 0.4、ZXing core/javase 3.5.3、SLF4J 2.0.16 |
| Python 服务 | Python 3 标准库 `ThreadingHTTPServer` + Pillow（主色调提取、相似推荐） |
| Java 统计服务 | JDK 内置 `HttpServer` + sqlite-jdbc（统计聚合、信用分，只读 SQLite） |
| x86-64 汇编 | GNU as（Intel 语法）、Windows x64 调用约定、w64devkit gcc 编译链接为 64 位原生 PE |
| 数据库 | SQLite（10 张表：users / categories / products / product_images / favorites / messages / orders / payments / browse_logs / verify_logs） |
| 质量保障 | 无第三方依赖的自动化测试套件 `tests/`（Node 22 fetch / Python unittest / PowerShell / 汇编基准） |

## 五种技术如何串起来

1. **发布商品**：前端上传表单 → Java 主后端保存图片与商品（事务）→ 调 Python `/dominant-color` 取封面主色调写入 `theme_color` → 详情页展示色卡。
2. **猜你喜欢**：详情页请求 Java 主后端 `/api/products/:id/similar` → 后端调 Python `/recommend`（同类目 + 标题相似 + 价格接近 + 浏览行为打分）→ 返回带推荐理由的卡片；Python 不可用时后端用 SQL 兜底。
3. **价格校验码**：详情页点击「生成校验码」→ Java 主后端 `ProcessBuilder` 调用 `asm/verify.exe <分>` → 汇编函数 `verify_code` 用 x86-64 指令跑 MurmurHash3 fmix32 混合 → 返回 `SG-xxxx`，用于核对价格未被篡改；另有 `GET /api/asm/credit` 调 `verify.exe --credit` 计算信用分。
4. **数据看板**：前端 `/dashboard` → Java 主后端 `/api/dashboard/overview` → 本地 SQL 聚合 `local`，并请求 Java 统计服务 `/stats/overview`（2500ms 超时，失败置 `java:null`）→ 合并后返回给前端 ECharts 渲染。
5. **卖家信用分**：`asm/verify.s` 的 `credit_score(completed, cancelled, listed)` 实现「`100 + 完成×5 − 取消×3 + 在架×1`，限幅 0–150」，可用 `verify.exe --credit 3 1 5` 单独调用得到 `117`；Java 统计服务在 `/stats/overview` 里按同一口径对 SQL 聚合结果算出信用榜。
6. **扫码支付（模拟）**：下单 → 主后端在事务内把商品置 `reserved`、建 `pending_payment` 订单、写 `payments`（5 分钟过期）→ `GET /api/payments/{token}` 返回 ZXing 生成的二维码 data URL → 点「模拟扫码支付」调 `POST /api/payments/{token}/mock-pay`，订单转 `pending` 待收货；超时由后台调度器（每 1 秒）+ 查询前惰性清理把支付置 `expired`、订单置 `cancelled`、商品释放回 `on_sale`。

## 截图

| 逛市场 | 商品详情 |
| --- | --- |
| ![逛市场](docs/images/02-market.jpg) | ![商品详情](docs/images/03-detail.jpg) |

| 发布闲置 | 数据看板 |
| --- | --- |
| ![发布闲置](docs/images/05-publish.jpg) | ![数据看板](docs/images/07-dashboard.jpg) |

| 登录注册 | 个人中心 |
| --- | --- |
| ![登录注册](docs/images/04-login.jpg) | ![个人中心](docs/images/06-profile.jpg) |

## 目录结构

```
shiguang-market/
├─ frontend/                 Vue 3 前端（独立项目）
│  ├─ src/views/             8 个页面：首页/市场/详情/发布/登录/个人中心/数据看板/支付收银台
│  ├─ src/components/        NavBar / SiteFooter / ProductCard / PaymentDialog
│  ├─ src/assets/banners/    首页轮播图 3 张（前端图片）
│  └─ vite.config.js          开发与预览代理 /api、/uploads → 3000；echarts/element/vendor 分包
├─ backend/                  Java 主后端（独立项目，唯一写库服务）
│  ├─ src/com/shiguang/      入口/路由/服务/数据访问等 Java 源码（见 backend/README.md）
│  ├─ lib/                   依赖 jar：sqlite-jdbc / gson / jbcrypt / zxing / slf4j
│  ├─ data/market.db         SQLite 数据库（运行 seed 后生成；含 WAL/-wal/-shm）
│  ├─ uploads/seed/         商品图 17 张（后端图片，通过 /uploads 提供）
│  ├─ out/                   编译产物（gitignore）
│  └─ build.ps1              编译脚本：javac -encoding UTF-8 -cp "lib/*" -d out
├─ py-service/               Python：/health /dominant-color /recommend（见 py-service/README.md）
├─ java-service/             Java 统计服务：/health /stats/overview /stats/credit（见 java-service/README.md）
├─ asm/                      x86-64 汇编：verify.s + main.c + build.ps1（见 asm/README.md）
├─ tests/                    自动化测试套件（见 tests/README.md）
├─ docs/images/              运行截图
├─ start-all.ps1 / stop-all.ps1   一键启动 / 停止全部服务
├─ .editorconfig             统一缩进与换行风格
└─ README.md
```

## 快速开始

环境要求：Node.js 20+（仅前端构建/预览用）、Python 3.10+（`pip install pillow`）、JDK 17+（本机 JDK 27）、gcc（可选，仅重新编译汇编时需要）。

```powershell
# 1. 前端依赖（只装前端；后端是 Java，没有 npm install）
cd frontend ; npm install --no-audit --no-fund ; cd ..

# 2. 编译汇编模块（需 w64devkit / MinGW gcc，产物 asm/verify.exe，自动自检）
cd asm ; powershell -ExecutionPolicy Bypass -File .\build.ps1 ; cd ..

# 3. 编译 Java 主后端（纯 javac，无需 Maven）
powershell -ExecutionPolicy Bypass -File .\backend\build.ps1

# 4. 一键启动全部服务（Python 8001 → Java 统计 8002 → Java 主后端 3000 → 前端 4173）
powershell -ExecutionPolicy Bypass -File .\start-all.ps1
```

`start-all.ps1` 会在源码比 class 新时自动重新编译 Java 主后端；首次无数据库时自动跑 `com.shiguang.Seed` 写入演示数据（4 用户 / 14 商品 / 17 张图 / 7 收藏 / 8 留言 / 5 订单）。

浏览器打开 <http://127.0.0.1:4173>。

**演示账号**：`demo` / `123456`（另有 `xiaolin`、`xiaoyu`、`xiaozhou`，密码同为 `123456`）

停止服务：`powershell -ExecutionPolicy Bypass -File .\stop-all.ps1`

### 环境变量 / JVM 参数（可选）

Java 主后端配置优先级：JVM `-D` 系统属性 > 环境变量 > 默认值。

| 配置项 | 环境变量 | JVM 参数 | 默认值 | 作用 |
| --- | --- | --- | --- | --- |
| 端口 | `PORT` | `-Dsg.port=` | `3000` | Java 主后端监听端口（1–65535） |
| 数据库文件 | `SG_DB_FILE` | `-Dsg.db=` | `backend/data/market.db` | SQLite 文件路径 |
| 上传目录 | `SG_UPLOAD_DIR` | `-Dsg.upload=` | `backend/uploads` | 商品图片存储目录 |
| 项目根目录 | `SG_PROJECT_ROOT` | `-Dsg.root=` | 自动向上查找 | 用于定位 `asm/verify.exe` 等资源 |
| Python 地址 | `PY_URL` | `-Dsg.pyUrl=` | `http://127.0.0.1:8001` | 主色调 / 推荐服务 |
| Java 统计地址 | `JAVA_URL` | `-Dsg.javaUrl=` | `http://127.0.0.1:8002` | 只读统计服务 |
| JWT 密钥 | `JWT_SECRET` | `-Dsg.jwtSecret=` | 开发兜底默认值 | HS256 签名密钥（生产环境务必注入） |
| 支付二维码有效期 | `SG_PAYMENT_TTL_SECONDS` | `-Dsg.paymentTtl=` | `300`（5 分钟） | 支付单超时秒数（1–86400） |
| 对外访问基址 | `SG_PUBLIC_BASE_URL` | `-Dsg.publicBaseUrl=` | `http://127.0.0.1:4173` | 二维码内容前缀，拼成 `<base>/pay/<token>` |
| 汇编程序路径 | `ASM_EXE` | `-Dsg.asm=` | `asm/verify.exe` | 命令行进程路径 |

## 自动化测试

```powershell
# 一键全链路测试（临时库副本 + 独立端口 3199/8199/8299，结束后自动清理进程）
pwsh -ExecutionPolicy Bypass -File tests/run-all.ps1
```

四套套件当前全部通过：

| 套件 | 口径 | 结果 |
| --- | --- | --- |
| `tests/smoke-api.mjs` | API 端到端冒烟：健康检查、分类、商品列表（分页/关键字/分类/排序/pageSize 上限）、详情、汇编校验码、登录鉴权、收藏、留言、下单→待支付→模拟支付→取消、看板、服务状态、404 | **49 PASS** |
| `tests/test-payment.mjs` | 微信/支付宝支付专项：两种方式下单、公开查询支付详情、mock-pay 成功与重复支付幂等、取消关闭、TTL 过期与过期后再支付 409、非法 pay_method 400、并发重复下单 409 | **50 PASS** |
| `tests/test-py.py` | Python 函数层单元测试：颜色分类、bigrams、主色调、路径穿越、推荐（临时库副本，不写主库） | **11 OK** |
| `tests/test-asm.ps1` | 汇编命令行基准：`19900 → SG-7869`、信用分 117 / 0 / 150、无参数用法 | **5 PASS** |

- 测试用独立端口：Java 主后端 `3199`、Python `8199`、Java 统计 `8299`，不占用 3000/8001/8002/4173。
- 支付过期用例：`run-all.ps1` 用 `-Dsg.paymentTtl=2` 把 TTL 压到 2 秒，过期用例等待约 3.2 秒自然过期（调度器每 1 秒清理一次 + 查询前惰性清理）。
- 详见 `tests/README.md`。

## 接口速览

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/auth/register`、`/api/auth/login` | 注册 / 登录，返回 JWT |
| GET / PUT | `/api/auth/me` | 当前用户信息与统计 / 修改资料（昵称/校区/简介/头像） |
| GET | `/api/products` | 列表，支持 `keyword` `category` `sort` `page` `pageSize` `status` `seller` |
| GET | `/api/products/:id` | 详情（含图片、卖家、是否已收藏） |
| POST | `/api/products` | 发布商品（multipart，`images` 最多 6 张） |
| PATCH / DELETE | `/api/products/:id/status`、`/api/products/:id` | 改状态 / 删除（存在订单记录时返回 409） |
| POST | `/api/products/:id/favorite` | 收藏 / 取消收藏 |
| GET / POST | `/api/products/:id/messages` | 留言列表 / 发表留言 |
| GET | `/api/products/:id/similar` | 相似推荐（Python 服务，失败 SQL 兜底） |
| GET | `/api/favorites` | 我的收藏 |
| POST / GET / PATCH | `/api/orders`、`/api/orders/:id` | 下单 / 我的订单 / 完成或取消 |
| GET | `/api/payments/{token}` | 公开支付详情：二维码 data URL、剩余秒数、订单与商品信息 |
| POST | `/api/payments/{token}/mock-pay` | 模拟扫码支付成功（幂等；过期/关闭返回 409） |
| GET | `/api/asm/verify?price=199` | x86-64 汇编价格校验码（`199 → SG-7869`） |
| GET | `/api/asm/credit?completed=3&cancelled=1&listed=5` | x86-64 汇编信用分（→ `117`） |
| GET | `/api/services/status` | 四个服务健康状态（backend/python/java/asm） |
| GET | `/api/dashboard/overview` | 看板汇总（本地 SQL 聚合 + Java 统计服务） |
| GET | `:8001/health` `/dominant-color?file=` `/recommend?product_id=&user_id=&limit=` | Python 服务 |
| GET | `:8002/health` `/stats/overview` `/stats/credit?completed=&cancelled=&listed=` | Java 统计服务 |

## 关于 x86-64 汇编模块

`asm/verify.s` 采用 GNU as 的 **Intel 语法**，遵循 Windows x64 调用约定（`rcx/rdx/r8` 传参，`eax` 返回），由 `asm/main.c` 这个薄壳做命令行参数解析与校验并输出 JSON：

| 函数 | 算法 | 示例 |
| --- | --- | --- |
| `verify_code(uint32_t cents)` | `x *= 0x9E3779B1`，再做 MurmurHash3 `fmix32` 三轮异或移位乘法，返回 `SG-<raw % 10000>` | `verify.exe 19900` → `SG-7869` |
| `credit_score(completed, cancelled, listed)` | `100 + completed*5 - cancelled*3 + listed`，限幅 `[0,150]` | `verify.exe --credit 3 1 5` → `117` |

构建：`asm/build.ps1` 调用 `gcc -O2 -Wall -Wextra -Werror main.c verify.s -o verify.exe` 生成 64 位原生可执行文件，并自动校验 PE32+ x86-64 与基准输出；Java 主后端在 `GET /api/asm/verify?price=` 中通过 `ProcessBuilder` 调用它（5 秒超时，不经 shell）。Java 统计服务的信用榜与汇编 `credit_score` 使用同一套计分口径，但由 SQL 聚合后在 Java 内计算（不依赖外部进程）。详见 `asm/README.md`。

## 模块文档

- `backend/README.md`：Java 主后端目录结构、依赖 jar、构建运行、配置项、接口分组与支付状态机
- `asm/README.md`：汇编函数、调用约定、命令行契约、构建自检与基准记录
- `py-service/README.md`：Python 服务依赖、启动方式与接口
- `java-service/README.md`：Java 统计服务编译、运行参数与接口
- `tests/README.md`：自动化测试套件说明与运行方式
- `docs/java-backend-contract.md`：Java 主后端与扫码支付接口/数据/文件边界契约

## 作者与仓库

- Git 仓库：`https://github.com/whl9696321/shiguang-market`
- 课程设计演示项目 · 2026
