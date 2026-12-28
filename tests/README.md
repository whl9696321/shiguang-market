# 自动化测试与质量保障套件（tests/）

本目录是拾光集市项目的自动化测试套件，只依赖项目现有技术栈（Node 22+ / Python 3.13 / JDK 27 / 汇编 verify.exe），无第三方测试框架。测试在临时库副本上运行，不污染主库 `backend/data/market.db`，所有自启动进程在结束后被强制清理。

## 文件说明

| 文件 | 用途 | 运行方式（项目根目录） |
| --- | --- | --- |
| `smoke-api.mjs` | Node 纯 `fetch` 的 Java 主后端 API 端到端冒烟：健康检查、分类、商品列表（分页/关键字/分类/排序/pageSize 上限）、商品详情、汇编校验码、登录鉴权、收藏、留言、下单→待支付→模拟支付→取消全流程、看板、服务状态（backend/python/java/asm）、404 | `BASE_URL=http://127.0.0.1:3199 node tests/smoke-api.mjs` |
| `test-payment.mjs` | 微信/支付宝扫码支付专项（纯 Node `fetch`）：两种支付方式下单、公开查询支付详情、mock-pay 支付成功与重复支付幂等、取消关闭支付、TTL 过期与过期后再支付 409、非法 pay_method 400、并发重复下单 409 | `BASE_URL=http://127.0.0.1:3199 node tests/test-payment.mjs` |
| `test-py.py` | Python `unittest`，`importlib` 加载 `py-service/service.py` 测函数层：颜色分类、bigrams、主色调、路径穿越、推荐接口（临时库副本，不写主库） | `python tests/test-py.py -v` |
| `test-asm.ps1` | PowerShell 7 测试 `asm/verify.exe`：19900 分 → `SG-7869`，信用分 117 / 0 / 150，无参数用法输出 | `pwsh -ExecutionPolicy Bypass -File tests/test-asm.ps1` |
| `run-all.ps1` | 一键全链路：准备临时库 → 编译 Java 主后端与 Java 统计服务 → 启动 Java 主后端(3199)/Python(8199)/Java 统计(8299) → 依次跑上述四套测试 → 汇总退出码并强杀进程、确认端口释放 | `pwsh -ExecutionPolicy Bypass -File tests/run-all.ps1` |

## 一键运行

```powershell
pwsh -ExecutionPolicy Bypass -File tests/run-all.ps1
```

- 端口分配：Java 主后端 `3199`、Python 图像/推荐服务 `8199`、Java 统计服务 `8299`（不占用 3000/8001/8002/4173）。
- 临时数据库：`.run/test/qa.db`（从 `.run/test/baseline.db` 复制；无基线时复制 `backend/data/market.db` 及其 `-wal/-shm`）。
- 临时上传目录：`.run/test/qa-uploads`（含 `backend/uploads/seed` 种子图片副本）。
- 编译产物：主后端 `.run/test/java-main-out`、统计服务 `.run/test/java-out-qa`；服务日志：`.run/test/qa-backend.log`、`qa-python.log`、`qa-java.log`（`.err.log` 为错误输出）。
- 主后端启动参数：`-Dsg.port=3199 -Dsg.db=<qa.db 绝对路径> -Dsg.upload=<qa-uploads 绝对路径> -Dsg.pyUrl=http://127.0.0.1:8199 -Dsg.javaUrl=http://127.0.0.1:8299 -Dsg.root=<项目根> -Dsg.paymentTtl=2`，classpath `java-main-out;backend/lib/*;java-service/lib/*`，工作目录 `backend`，入口 `com.shiguang.Main`。

## 支付测试说明

- 本机为演示环境，没有真实微信/支付宝商户号，支付走模拟扫码：`POST /api/payments/{token}/mock-pay` 标记支付成功。
- 契约默认支付二维码有效期 300 秒（5 分钟）；`run-all.ps1` 用 `-Dsg.paymentTtl=2` 把 TTL 压到 **2 秒**，`test-payment.mjs` 的过期用例会等待约 3.2 秒让订单自然过期（调度器每 1 秒清理一次 + 查询前惰性清理）。
- 单独跑 `test-payment.mjs` 时，主后端必须也是短 TTL（2 秒左右）启动；若用默认 300 秒 TTL，过期用例不会在等待窗口内触发，会报 FAIL。
- 支付状态机：`pending_payment`（待支付）→ `pending`（已支付待收货）/ `cancelled`（超时或取消）；支付流水 `pending → paid / expired / closed`；商品 `on_sale → reserved → on_sale / sold`。

## 单独运行某个套件

后端已在本地启动时：

```powershell
# 1. API 冒烟（默认 BASE_URL=http://127.0.0.1:3000）
$env:BASE_URL = 'http://127.0.0.1:3199'
node tests/smoke-api.mjs

# 2. 支付专项（主后端需以短 TTL 启动）
$env:BASE_URL = 'http://127.0.0.1:3199'
node tests/test-payment.mjs

# 3. Python 函数层（不需要起 HTTP 服务）
python tests/test-py.py -v

# 4. 汇编命令行
pwsh -ExecutionPolicy Bypass -File tests/test-asm.ps1
```

## 前置条件

- Node 22+（全局 `fetch` / `Buffer` / `Promise.all`）
- Python 3.10+ + Pillow（`pip install Pillow`）
- JDK 17+（`javac` / `java`）；`backend/lib` 提供 gson/jbcrypt/zxing，`java-service/lib` 提供 sqlite-jdbc/slf4j，主后端运行时 classpath 同时引用两处
- `asm/verify.exe` 已编译（缺失时 `test-asm.ps1` 会提示 SKIP）

## 约定

- 演示账号：`demo / 123456`，仅作为测试夹具，不含其他凭据。
- 每个用例打印 `PASS` / `FAIL`；任一失败对应脚本退出码为 `1`，`run-all.ps1` 整体失败退出码为 `1`。
- 测试只读取源码；本套件内脚本（`run-all.ps1` 及各测试文件）不修改任何业务源码、不操作真实数据库。
