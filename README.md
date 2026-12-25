# 拾光集市 · 校园二手闲置交易平台

> 课程设计 · 中型全栈项目 —— 前后端独立部署、通过 HTTP 接口互相联系，融合 **Node.js + Java + Python + x86-64 汇编 + SQLite** 五种技术栈。

![首页](docs/images/01-home.jpg)

## 项目简介

「拾光集市」是一个面向高校学生的二手闲置交易平台：同学可以发布闲置、按分类/关键词/价格筛选、收藏、留言咨询、下单预订，卖家可以确认成交或取消；平台提供数据看板、Python 智能推荐与图像取色、Java 统计服务，以及 x86-64 原生汇编实现的「价格防篡改校验码」与「卖家信用分」。

## 功能一览

| 模块 | 功能 |
| --- | --- |
| 首页 | 轮播 Banner、平台数据概览、8 大分类入口、热门好物、最新上架 |
| 逛市场 | 关键词搜索、分类筛选、价格排序、分页 |
| 商品详情 | 多图轮播、主色调标签（Python 提取）、x86-64 价格校验码、收藏、留言板、立即购买、猜你喜欢（Python 推荐） |
| 发布闲置 | 多图上传（最多 6 张）、分类/成色/价格/原价/交易地点、发布后自动提取封面主色调 |
| 个人中心 | 我的发布（改状态、删除）、我买到的、我卖出的（确认完成/取消）、我的收藏、资料编辑 |
| 数据看板 | 6 项指标卡、近 7 日订单与成交额趋势、分类分布、价格区间、卖家信用榜（Java 计算）、原始汇总 |
| 登录注册 | JWT 鉴权，注册 / 登录 / 演示账号一键填入 |

## 系统架构

```
┌───────────────────────────────┐
│  前端  Vue 3 + Vite + Element Plus + ECharts + Pinia   (端口 4173 / 5173)
└───────────────┬───────────────┘
                │  /api  /uploads  (HTTP 代理)
┌───────────────▼───────────────┐
│  Node 主后端  Express + SQLite (端口 3000)  ←—— 唯一读写数据库的服务
│  认证 / 商品 / 收藏 / 留言 / 订单 / 上传 / 汇总
└───────┬───────────────┬───────┬───────────────┐
        │ HTTP          │ HTTP  │ spawn         │ HTTP
┌───────▼──────┐ ┌──────▼───────┐ ┌──────▼──────┐ ┌──────▼──────────┐
│ Python 服务  │ │ Java 服务    │ │ 汇编校验模块 │ │ SQLite 数据库   │
│ 8001         │ │ 8002         │ │ verify.exe  │ │ backend/data/   │
│ Pillow 取色  │ │ HttpServer + │ │ x86-64 原生 │ │ market.db       │
│ 推荐算法     │ │ sqlite-jdbc  │ │ 校验码/信用分│ └─────────────────┘
└──────────────┘ └──────────────┘ └─────────────┘
```

- **前后端彻底分离**：前端是独立的 Vue 3 SPA（`frontend/`），只通过 `/api` 接口与后端通信；后端是独立的 Express 服务（`backend/`），可单独部署、单独测试。
- **多服务协作**：Node 后端是总入口，负责写库与聚合；Python 服务只读数据库做图像与推荐计算；Java 服务用 JDBC 直连同一个 SQLite 文件输出统计结果；x86-64 汇编程序以命令行进程方式被 Node 调用。
- **统一契约**：所有接口统一返回 JSON；鉴权使用 `Authorization: Bearer <JWT>`；图片通过 `/uploads/...` 静态访问。

## 技术栈

| 层 | 技术 |
| --- | --- |
| 前端 | Vue 3 (`<script setup>`)、Vue Router、Pinia、Element Plus、ECharts、Axios、Vite |
| Node 主后端 | Node.js、Express 4、better-sqlite3、jsonwebtoken、bcryptjs、multer |
| Python 服务 | Python 3 标准库 `ThreadingHTTPServer` + Pillow（主色调提取、相似推荐） |
| Java 服务 | JDK 内置 `com.sun.net.httpserver.HttpServer` + sqlite-jdbc（统计聚合、信用分） |
| x86-64 汇编 | GNU as（Intel 语法）、Windows x64 调用约定、w64devkit gcc 编译链接为 64 位原生 PE |
| 数据库 | SQLite（9 张表：users / categories / products / product_images / favorites / messages / orders / browse_logs / verify_logs） |

## 五种技术如何串起来

1. **发布商品**：前端上传表单 → Node 保存图片与商品 → 调 Python `/dominant-color` 取封面主色调写入 `theme_color` → 详情页展示色卡。
2. **猜你喜欢**：详情页请求 Node `/api/products/:id/similar` → Node 调 Python `/recommend`（同类目 + 标题相似 + 价格接近 + 浏览行为打分）→ 返回带推荐理由的卡片；Python 不可用时 Node 用 SQL 兜底。
3. **价格校验码**：详情页点击「生成校验码」→ Node `spawn` 调用 `asm/verify.exe <分>` → 汇编函数 `verify_code` 用 x86-64 指令跑 MurmurHash3 fmix32 混合 → 返回 `SG-xxxx`，用于核对价格未被篡改。
4. **数据看板**：前端 `/dashboard` → Node `/api/dashboard/overview` → 调 Java `/stats/overview`（sqlite-jdbc 直接读库，算总量、成交率、分类分布、信用榜）→ Node 合并本地统计后返回给前端 ECharts 渲染。
5. **卖家信用分**：`asm/verify.s` 的 `credit_score(completed, cancelled, listed)` 实现「`100 + 完成×5 − 取消×3 + 在架×1`，限幅 0–150」，可用 `verify.exe --credit 3 1 5` 单独调用得到 `117`；Java 统计服务在 `/stats/overview` 里按同一口径对 SQL 聚合结果算出信用榜（周阿澈 114、林小满 110、余小鱼 102）。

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
│  ├─ src/views/             7 个页面：首页/市场/详情/发布/登录/个人中心/数据看板
│  ├─ src/components/        NavBar / SiteFooter / ProductCard
│  ├─ src/assets/banners/    首页轮播图 3 张（前端图片）
│  └─ vite.config.js         开发与预览代理 /api、/uploads → 3000
├─ backend/                  Node.js 主后端（独立项目）
│  ├─ src/routes/            auth / products / favorites / orders / system
│  ├─ src/seed.js            种子数据：8 分类、4 用户、14 商品、17 图、收藏/留言/订单
│  ├─ uploads/seed/          商品图 17 张（后端图片，通过 /uploads 提供）
│  └─ data/market.db         SQLite 数据库（运行 seed 后生成）
├─ py-service/service.py     Python：/health /dominant-color /recommend
├─ java-service/             Java：/health /stats/overview（含 lib/sqlite-jdbc）
├─ asm/                      x86-64 汇编：verify.s + main.c + build.ps1
├─ docs/images/              运行截图
├─ start-all.ps1 / stop-all.ps1   一键启动 / 停止全部服务
└─ README.md
```

## 快速开始

环境要求：Node.js 18+、Python 3.10+（`pip install pillow`）、JDK 17+、gcc（可选，仅重新编译汇编时需要，或直接使用仓库构建步骤）。

```powershell
# 1. 安装依赖
cd backend  ; npm install ; cd ..
cd frontend ; npm install ; cd ..
python -m pip install pillow

# 2. 编译汇编模块（需 w64devkit / MinGW gcc，产物 asm/verify.exe）
cd asm ; powershell -ExecutionPolicy Bypass -File .\build.ps1 ; cd ..

# 3. 编译 Java 服务
cd java-service
javac -encoding UTF-8 -cp "lib/*" -d out src/StatsServer.java
cd ..

# 4. 一键启动四个服务（Python 8001 → Java 8002 → Node 3000 → 前端 4173）
powershell -ExecutionPolicy Bypass -File .\start-all.ps1
```

浏览器打开 <http://127.0.0.1:4173>。首次运行 `start-all.ps1` 会自动建库并导入种子数据。

**演示账号**：`demo` / `123456`（另有 `xiaolin`、`xiaoyu`、`xiaozhou`，密码同为 `123456`）

停止服务：`powershell -ExecutionPolicy Bypass -File .\stop-all.ps1`

## 接口速览

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/auth/register`、`/api/auth/login` | 注册 / 登录，返回 JWT |
| GET / PUT | `/api/auth/me` | 当前用户信息与统计 / 修改资料 |
| GET | `/api/products` | 列表，支持 `keyword` `category` `sort` `page` `pageSize` `status` `seller` |
| GET | `/api/products/:id` | 详情（含图片、卖家、是否已收藏） |
| POST | `/api/products` | 发布商品（multipart，`images` 最多 6 张） |
| PATCH / DELETE | `/api/products/:id/status`、`/api/products/:id` | 改状态 / 删除 |
| POST | `/api/products/:id/favorite` | 收藏 / 取消收藏 |
| GET / POST | `/api/products/:id/messages` | 留言列表 / 发表留言 |
| GET | `/api/products/:id/similar` | 相似推荐（Python 服务） |
| GET | `/api/favorites` | 我的收藏 |
| POST / GET / PATCH | `/api/orders`、`/api/orders/:id` | 下单 / 我的订单 / 完成或取消 |
| GET | `/api/asm/verify?price=199` | x86-64 汇编价格校验码 |
| GET | `/api/services/status` | 四个服务健康状态 |
| GET | `/api/dashboard/overview` | 看板汇总（Node 本地 + Java 统计） |
| GET | `:8001/health` `/dominant-color?file=` `/recommend?product_id=&user_id=&limit=` | Python 服务 |
| GET | `:8002/health` `/stats/overview` | Java 服务 |

## 关于 x86-64 汇编模块

`asm/verify.s` 采用 GNU as 的 **Intel 语法**，遵循 Windows x64 调用约定（`rcx/rdx/r8` 传参，`eax` 返回），由 `asm/main.c` 这个薄壳做命令行参数解析并输出 JSON：

| 函数 | 算法 | 示例 |
| --- | --- | --- |
| `verify_code(uint32_t cents)` | `x *= 0x9E3779B1`，再做 MurmurHash3 `fmix32` 三轮异或移位乘法，返回 `SG-<raw % 10000>` | `verify.exe 19900` → `SG-7869` |
| `credit_score(completed, cancelled, listed)` | `100 + completed*5 - cancelled*3 + listed*1`，限幅 `[0,150]` | `verify.exe --credit 3 1 5` → `117` |

构建：`asm/build.ps1` 调用 `gcc -O2 main.c verify.s -o verify.exe` 生成 64 位原生可执行文件；Node 后端在 `GET /api/asm/verify?price=` 中通过 `child_process.spawnSync` 调用它。Java 服务的信用榜与汇编 `credit_score` 使用同一套计分口径，但由 SQL 聚合后在 Java 内计算（不依赖外部进程）。

## 作者与仓库

- Git 仓库：`https://github.com/whl9696321/shiguang-market`
- 课程设计演示项目 · 2026