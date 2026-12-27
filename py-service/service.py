#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
拾光集市 · Python 辅助服务（默认端口 8001，可用环境变量 PY_PORT 覆盖）
  1) GET    /health                            健康检查
  2) GET    /dominant-color?file=seed/x.jpg    用 Pillow 提取图片主色调
  3) GET    /recommend?product_id=1&user_id=4&limit=6
                                               基于 SQLite 的相似商品推荐（只读）
  4) HEAD   与 OPTIONS 也已支持

只用标准库 + Pillow，无需框架。
"""
import colorsys
import json
import logging
import os
import sqlite3
import threading
from collections import OrderedDict
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

from PIL import Image, UnidentifiedImageError

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
PROJECT_ROOT = os.path.dirname(BASE_DIR)
UPLOAD_DIR = os.path.realpath(os.path.join(PROJECT_ROOT, "backend", "uploads"))
DB_FILE = os.path.join(PROJECT_ROOT, "backend", "data", "market.db")
HOST = "127.0.0.1"
PORT = int(os.environ.get("PY_PORT", "8001"))
SERVICE_NAME = "shiguang-py-service"

ALLOWED_IMG_EXTS = {".jpg", ".jpeg", ".png", ".gif", ".bmp", ".webp"}
CACHE_MAX = 256
LIMIT_MIN, LIMIT_MAX, LIMIT_DEFAULT = 1, 12, 6

logging.basicConfig(level=logging.INFO, format="[py-service] %(message)s")
log = logging.getLogger("py-service")

COLOR_NAMES = [
    (15, "红"), (40, "橙"), (65, "黄"), (95, "黄绿"), (155, "绿"),
    (195, "青"), (255, "蓝"), (290, "紫"), (340, "粉"), (360, "红"),
]


def color_name(r, g, b):
    h, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
    if v < 0.16:
        return "黑"
    if s < 0.10:
        return "灰白" if v > 0.78 else "灰"
    deg = h * 360
    for limit, name in COLOR_NAMES:
        if deg <= limit:
            return name
    return "红"


# ---------------------------------------------------------------------------
# 主色调内存缓存：key=realpath，value=(mtime_ns, size, result)，线程安全 LRU
# ---------------------------------------------------------------------------
_color_cache = OrderedDict()
_color_cache_lock = threading.Lock()


def _cache_get(path_key, mtime_ns, size):
    with _color_cache_lock:
        entry = _color_cache.get(path_key)
        if entry is not None and entry[0] == mtime_ns and entry[1] == size:
            _color_cache.move_to_end(path_key)
            return entry[2]
        return None


def _cache_put(path_key, mtime_ns, size, result):
    with _color_cache_lock:
        _color_cache[path_key] = (mtime_ns, size, result)
        _color_cache.move_to_end(path_key)
        while len(_color_cache) > CACHE_MAX:
            _color_cache.popitem(last=False)


def _resolve_upload_path(file_rel):
    """把请求中的相对路径解析为 uploads 目录下的真实路径；越权/非图片扩展名返回 None。"""
    if not file_rel:
        return None
    ext = os.path.splitext(file_rel)[1].lower()
    if ext not in ALLOWED_IMG_EXTS:
        return None
    full = os.path.realpath(os.path.join(UPLOAD_DIR, file_rel))
    try:
        if os.path.commonpath([UPLOAD_DIR, full]) != UPLOAD_DIR:
            return None
    except ValueError:
        return None
    if full == UPLOAD_DIR:
        return None
    return full


def dominant_color(file_rel):
    """打开 backend/uploads/<file_rel>，量化取出现次数最多的主色（带缓存）。"""
    full = _resolve_upload_path(file_rel)
    if full is None or not os.path.isfile(full):
        raise FileNotFoundError(file_rel)

    st = os.stat(full)
    cached = _cache_get(full, st.st_mtime_ns, st.st_size)
    if cached is not None:
        return cached

    with Image.open(full) as im:
        w, h = im.size
        small = im.convert("RGB").resize((64, 64))
        q = small.quantize(colors=6, method=Image.Quantize.MEDIANCUT)
        palette = q.getpalette()
        counts = sorted(q.getcolors(), reverse=True)
        # 跳过占比极小的颜色，优先取第一个非纯白/纯黑的主色（若都是白/黑再退回第一）
        chosen = counts[0][1]
        for cnt, idx in counts:
            r, g, b = palette[idx * 3: idx * 3 + 3]
            if not (r > 245 and g > 245 and b > 245) and not (r < 12 and g < 12 and b < 12):
                chosen = idx
                break
        r, g, b = palette[chosen * 3: chosen * 3 + 3]
        result = {
            "ok": True,
            "file": file_rel,
            "hex": "#%02X%02X%02X" % (r, g, b),
            "rgb": [r, g, b],
            "name": color_name(r, g, b),
            "size": [w, h],
            "service": SERVICE_NAME,
        }
    _cache_put(full, st.st_mtime_ns, st.st_size, result)
    return result


def bigrams(text):
    t = "".join(
        ch for ch in (text or "") if "\u4e00" <= ch <= "\u9fff" or ch.isalnum()
    ).lower()
    if len(t) < 2:
        return set(t)
    return {t[i:i + 2] for i in range(len(t) - 1)}


def recommend(product_id, user_id=None, limit=6):
    """相似商品推荐：只读连接、短连接使用完即关。

    权重口径（保持不变）：同类目 40 / 描述相似 30 / 价格相近 20 / 热度 10 /
    常逛分类 12 / 浏览过 6。
    """
    con = sqlite3.connect(f"file:{DB_FILE}?mode=ro", uri=True, timeout=2)
    con.row_factory = sqlite3.Row
    try:
        rows = con.execute(
            """SELECT p.*, u.nickname AS seller_nickname, c.name AS category_name,
                      (SELECT url FROM product_images pi WHERE pi.product_id = p.id ORDER BY pi.sort, pi.id LIMIT 1) AS cover,
                      (SELECT COUNT(*) FROM favorites f WHERE f.product_id = p.id) AS favorite_count
               FROM products p
               JOIN users u ON u.id = p.user_id
               JOIN categories c ON c.id = p.category_id
               WHERE p.status = 'on_sale'"""
        ).fetchall()
        products = [dict(r) for r in rows]

        target = next((p for p in products if p["id"] == product_id), None)
        if target is None:
            t = con.execute(
                "SELECT * FROM products WHERE id = ?", (product_id,)
            ).fetchone()
            if t is None:
                return []
            target = dict(t)

        viewed_cats, viewed_ids = set(), set()
        if user_id is not None:
            for r in con.execute(
                """SELECT DISTINCT p.category_id AS c, b.product_id AS pid
                   FROM browse_logs b JOIN products p ON p.id = b.product_id
                   WHERE b.user_id = ? ORDER BY b.id DESC LIMIT 30""",
                (user_id,),
            ):
                viewed_cats.add(r["c"])
                viewed_ids.add(r["pid"])

        t_bg = bigrams((target.get("title") or "") + (target.get("description") or ""))
        try:
            t_price = float(target.get("price") or 1)
        except (TypeError, ValueError):
            t_price = 1.0

        scored = []
        for p in products:
            if p["id"] == target["id"]:
                continue
            score, reasons = 0.0, []

            if p["category_id"] == target.get("category_id"):
                score += 40
                reasons.append("同类目")

            p_bg = bigrams((p.get("title") or "") + (p.get("description") or ""))
            inter = len(t_bg & p_bg)
            if t_bg and inter:
                sim = inter / (len(t_bg) + 8)
                score += min(sim, 1.0) * 30
                if sim > 0.06:
                    reasons.append("描述相似")

            try:
                p_price = float(p.get("price") or 0)
            except (TypeError, ValueError):
                p_price = 0.0
            diff = abs(p_price - t_price) / max(t_price, 1.0)
            if diff < 1.0:
                score += (1 - diff) * 20
                if diff < 0.25:
                    reasons.append("价格相近")

            score += min(p.get("views") or 0, 500) / 500.0 * 10

            if p["category_id"] in viewed_cats:
                score += 12
                reasons.append("你常逛的分类")
            if p["id"] in viewed_ids:
                score += 6
                reasons.append("你浏览过")

            p["score"] = round(score, 1)
            p["reason"] = " · ".join(reasons[:3]) or "编辑精选"
            scored.append(p)

        scored.sort(key=lambda x: (-x["score"], -(x.get("views") or 0)))
        return scored[:limit]
    finally:
        con.close()


def _parse_int(raw, default=None):
    """宽松解析整数；失败返回 default。"""
    if raw is None or raw == "":
        return default
    try:
        return int(str(raw).strip())
    except (TypeError, ValueError):
        return None


class Handler(BaseHTTPRequestHandler):
    server_version = "ShiguangPy/1.1"
    sys_version = ""

    def log_message(self, fmt_, *args):  # 简洁日志
        log.info("%s %s", self.address_string(), fmt_ % args)

    # ---- 响应基础工具 -------------------------------------------------------
    def _write_json(self, obj, code=200, head=False):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "*")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        if not head:
            self.wfile.write(body)

    def _send_error(self, code, message, head=False):
        self._write_json({"ok": False, "message": message}, code, head=head)

    # ---- 路由 ---------------------------------------------------------------
    def _route(self, path, q, head):
        if path == "/health":
            return self._write_json(
                {"ok": True, "service": SERVICE_NAME, "port": PORT,
                 "engine": "Python 3 + Pillow"},
                head=head,
            )

        if path == "/dominant-color":
            f = (q.get("file") or [""])[0]
            if not f:
                return self._send_error(400, "缺少 file 参数", head=head)
            try:
                return self._write_json(dominant_color(f), head=head)
            except FileNotFoundError:
                return self._send_error(404, "图片不存在或不可访问", head=head)
            except (UnidentifiedImageError, OSError):
                return self._send_error(400, "无法识别的图片文件", head=head)

        if path == "/recommend":
            pid = _parse_int((q.get("product_id") or [None])[0])
            if pid is None or pid <= 0:
                return self._send_error(400, "product_id 非法", head=head)

            limit_raw = (q.get("limit") or [None])[0]
            limit = _parse_int(limit_raw, default=LIMIT_DEFAULT)
            if limit_raw is not None and str(limit_raw).strip() != "" and limit is None:
                return self._send_error(400, "limit 非法", head=head)
            limit = max(LIMIT_MIN, min(LIMIT_MAX, limit))

            uid_raw = (q.get("user_id") or [None])[0]
            user_id = _parse_int(uid_raw)
            if uid_raw is not None and str(uid_raw).strip() != "" and user_id is None:
                user_id = None  # user_id 非法时忽略，不影响推荐

            return self._write_json(recommend(pid, user_id, limit), head=head)

        return self._send_error(404, "not found", head=head)

    def _dispatch(self, head=False):
        u = urlparse(self.path)
        q = parse_qs(u.query)
        path = u.path.rstrip("/") or "/"
        try:
            self._route(path, q, head)
        except Exception:  # noqa: BLE001
            log.exception("请求处理异常")
            self._send_error(500, "内部错误", head=head)

    def do_GET(self):
        self._dispatch(head=False)

    def do_HEAD(self):
        self._dispatch(head=True)

    def do_OPTIONS(self):
        self.send_response(204)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "*")
        self.send_header("Content-Length", "0")
        self.end_headers()


def main():
    server = ThreadingHTTPServer((HOST, PORT), Handler)
    log.info("http://%s:%d  上传目录: %s", HOST, PORT, UPLOAD_DIR)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        log.info("收到中断信号，正在退出…")
    finally:
        server.shutdown()
        server.server_close()
        log.info("已退出")


if __name__ == "__main__":
    main()
