# 拾光集市 · Java 统计服务

纯 JDK `com.sun.net.httpserver.HttpServer` + sqlite-jdbc，直连 SQLite（优先只读模式），默认端口 **8002**。

> 注意：项目主后端已由 Java 实现（见 `../backend/README.md`，端口 3000，是唯一写库服务）；本服务**不再承担主后端角色**，仅在 8002 对同一个 SQLite 文件做只读统计聚合，供看板 `/api/dashboard/overview` 调用。

## 编译

```powershell
# 在 java-service 目录下
powershell -ExecutionPolicy Bypass -File .\build.ps1
```

产物：`out\StatsServer.class`（已 gitignore）。

## 运行

```powershell
java -Dport=8002 -Ddb.path=..\backend\data\market.db -cp "out;lib/*" StatsServer
```

- 端口：`-Dport=<端口>`（默认 8002）。
- 数据库路径：`-Ddb.path=<路径>`；其次读环境变量 `SG_DB_FILE`；都未指定时按候选路径自动查找 `backend/data/market.db`。

## 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/health` | 健康检查 |
| GET | `/stats/overview` | 看板：总量、分类分布、近 7 日订单、价格区间、卖家信用榜 |
| GET | `/stats/credit?completed=&cancelled=&listed=` | 信用分：`clamp(100 + completed*5 - cancelled*3 + listed, 0, 150)`（与汇编 `credit_score` 同口径） |

其余路径返回 404 JSON；非 GET 返回 405 JSON；支持 OPTIONS 预检；响应均为 `application/json; charset=utf-8` 并带 CORS 头。
