# 自动化测试与质量保障套件（tests/）

本目录是拾光集市项目的自动化测试套件，只依赖项目现有技术栈（Node 22 / Python 3.13 / JDK 27 / 汇编 verify.exe），无第三方测试框架。测试在临时库副本上运行，不污染主库，所有自启动进程在结束后被强制清理。

## 文件说明

| 文件 | 用途 | 运行方式（项目根目录） |
| --- | --- | --- |
| `smoke-api.mjs` | Node 22 纯 `fetch` 的后端 API 端到端冒烟测试：健康检查、分类、商品列表（分页/关键字/分类/排序/pageSize 上限）、商品详情、汇编校验码、登录鉴权、收藏、留言、下单→预留→取消全流程、看板、服务状态、404 | `BASE_URL=http://127.0.0.1:3199 node tests/smoke-api.mjs` |
| `test-py.py` | Python `unittest`，`importlib` 加载 `py-service/service.py` 测函数层：颜色分类、bigrams、主色调、路径穿越、推荐接口（临时库副本，不写主库） | `python tests/test-py.py -v` |
| `test-asm.ps1` | PowerShell 7 测试 `asm/verify.exe`：19900 分 → `SG-7869`，信用分 117 / 0 / 150，无参数用法输出 | `pwsh -ExecutionPolicy Bypass -File tests/test-asm.ps1` |
| `run-all.ps1` | 一键全链路：准备临时库 → 编译并启动 Java → 启动后端(3199)/Python(8199)/Java(8299) → 依次跑上述三套测试 → 汇总退出码并强杀进程、确认端口释放 | `pwsh -ExecutionPolicy Bypass -File tests/run-all.ps1` |

## 一键运行

```powershell
pwsh -ExecutionPolicy Bypass -File tests/run-all.ps1
```

- 端口分配：后端 `3199`、Python `8199`、Java `8299`（不占用 3000/8001/8002/4173）。
- 临时数据库：`.run/test/qa.db`（从 `.run/test/baseline.db` 复制；无基线时对 `backend/data/market.db` 做 `wal_checkpoint(TRUNCATE)` 后复制）。
- 临时上传目录：`.run/test/qa-uploads`（含 `backend/uploads/seed` 种子图片副本）；Java 编译输出：`.run/test/java-out-qa`。
- 服务日志：`.run/test/qa-backend.log`、`qa-python.log`、`qa-java.log`。

## 单独运行某个套件

后端已在本地启动时：

```powershell
# 1. API 冒烟（默认 BASE_URL=http://127.0.0.1:3000）
$env:BASE_URL = 'http://127.0.0.1:3199'
node tests/smoke-api.mjs

# 2. Python 函数层（不需要起 HTTP 服务）
python tests/test-py.py -v

# 3. 汇编命令行
pwsh -ExecutionPolicy Bypass -File tests/test-asm.ps1
```

## 前置条件

- Node 22（全局 `fetch` / `FormData` / `Blob`）
- Python 3.13 + Pillow（`pip install Pillow`）
- JDK 27（`javac` / `java`），`java-service/lib` 下已有 sqlite-jdbc 等依赖
- `asm/verify.exe` 已编译（缺失时 `test-asm.ps1` 会提示 SKIP）

## 约定

- 演示账号：`demo / 123456`，仅作为测试夹具，不含其他凭据。
- 每个用例打印 `PASS` / `FAIL`；任一失败对应脚本退出码为 `1`，`run-all.ps1` 整体失败退出码为 `1`。
- 测试只读取源码；本套件内脚本不修改任何业务源码。
