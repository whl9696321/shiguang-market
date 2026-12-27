# py-service · 拾光集市 Python 辅助服务

基于 Python 3 标准库 `ThreadingHTTPServer` + Pillow，提供图片主色调提取与相似商品推荐。

## 依赖安装

```powershell
pip install -r py-service/requirements.txt
```

## 启动

```powershell
# 默认端口 8001
python py-service/service.py

# 通过环境变量覆盖端口（测试可用 8104）
$env:PY_PORT='8104'
python py-service/service.py
```

## 接口

- `GET /health`：健康检查。
- `GET /dominant-color?file=seed/p01-a.jpg`：返回图片主色调（hex / rgb / 中文名 / 尺寸）。文件相对 `backend/uploads` 解析。
- `GET /recommend?product_id=1&user_id=4&limit=6`：相似商品推荐 JSON 数组，`limit` 取值范围 1–12。
- 同时支持 `HEAD` 与 `OPTIONS`。

数据库只读访问 `backend/data/market.db`，不写入。
