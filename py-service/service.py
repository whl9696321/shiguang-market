#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
拾光集市 · Python 辅助服务（端口 8001）
  1) GET /health                          健康检查
  2) GET /dominant-color?file=seed/x.jpg  用 Pillow 提取图片主色调
  3) GET /recommend?product_id=1&user_id=4&limit=6
                                          基于 SQLite 的相似商品推荐（同分类 + 标题相似 + 价格相近 + 浏览行为）
只用标准库 + Pillow，无需框架。
"""
import colorsys
import json
import math
import os
import sqlite3
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

from PIL import Image

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
PROJECT_ROOT = os.path.dirname(BASE_DIR)
UPLOAD_DIR = os.path.join(PROJECT_ROOT, "backend", "uploads")
DB_FILE = os.path.join(PROJECT_ROOT, "backend", "data", "market.db")
HOST, PORT = "127.0.0.1", int(os.environ.get("PY_PORT", "8001"))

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


def dominant_color(file_rel):
    """打开 backend/uploads/<file_rel>，量化取出现次数最多的主色"""
    # 防止路径穿越
    full = os.path.normpath(os.path.join(UPLOAD_DIR, file_rel))
    if not full.startswith(os.path.normpath(UPLOAD_DIR)) or not os.path.isfile(full):
        raise FileNotFoundError(file_rel)
    with Image.open(full) as im:
        w, h = im.size
        small = im.convert("RGB").resize((64, 64))
        q = small.quantize(colors=6, method=Image.Quantize.MEDIANCUT)
        palette = q.getpalette()
        counts = sorted(q.getcolors(), reverse=True)
        # 跳过占比极小的颜色，取第一个非纯白/纯黑的主色（若都是白/黑再退回第一）
        chosen = counts[0][1]
        for cnt, idx in counts:
            r, g, b = palette[idx * 3: idx * 3 + 3]
            if not (r > 245 and g > 245 and b > 245) and not (r < 12 and g < 12 and b < 12):
                chosen = idx
                break
        r, g, b = palette[chosen * 3: chosen * 3 + 3]
        return {
            "ok": True,
            "file": file_rel,
            "hex": "#%02X%02X%02X" % (r, g, b),
            "rgb": [r, g, b],
            "name": color_name(r, g, b),
            "size": [w, h],
            "service": "shiguang-py-service",
        }


def bigrams(text):
    t = "".join(ch for ch in (text or "") if "\u4e00" <= ch <= "\u9fff" or ch.isalnum()).lower()
    if len(t) < 2:
        return set(t)
    return {t[i:i + 2] for i in range(len(t) - 1)}


def recommend(product_id, user_id=None, limit=6):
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
        target = next((p for p in products if p["id"] == int(product_id)), None)
        if target is None:
            # 目标可能已售出：直接查库拿基础信息
            t = con.execute("SELECT * FROM products WHERE id = ?", (int(product_id),)).fetchone()
            if t is None:
                return []
            target = dict(t)

        viewed_cats = set()
        viewed_ids = set()
        if user_id:
            for r in con.execute(
                "SELECT DISTINCT p.category_id AS c, b.product_id AS pid FROM browse_logs b JOIN products p ON p.id = b.product_id WHERE b.user_id = ? ORDER BY b.id DESC LIMIT 30",
                (int(user_id),),
            ):
                viewed_cats.add(r["c"])
                viewed_ids.add(r["pid"])

        t_bg = bigrams(target.get("title", "") + target.get("description", ""))
        t_price = float(target.get("price") or 1)
        scored = []
        for p in products:
            if p["id"] == target["id"]:
                continue
            score, reasons = 0.0, []
            if p["category_id"] == target.get("category_id"):
                score += 40
                reasons.append("同类目")
            p_bg = bigrams(p.get("title", "") + p.get("description", ""))
            inter = len(t_bg & p_bg)
            if t_bg and inter:
                sim = inter / (len(t_bg) + 8)
                score += min(sim, 1.0) * 30
                if sim > 0.06:
                    reasons.append("描述相似")
            diff = abs(float(p["price"]) - t_price) / max(t_price, 1.0)
            if diff < 1.0:
                score += (1 - diff) * 20
                if diff < 0.25:
                    reasons.append("价格相近")
            score += min(p.get("views", 0), 500) / 500.0 * 10
            if p["category_id"] in viewed_cats:
                score += 12
                reasons.append("你常逛的分类")
            if p["id"] in viewed_ids:
                score += 6
                reasons.append("你浏览过")
            p["score"] = round(score, 1)
            p["reason"] = " · ".join(reasons[:3]) or "编辑精选"
            scored.append(p)
        scored.sort(key=lambda x: (-x["score"], -x.get("views", 0)))
        return scored[: int(limit)]
    finally:
        con.close()


class Handler(BaseHTTPRequestHandler):
    server_version = "ShiguangPy/1.0"

    def log_message(self, fmt_, *args):  # 简洁日志
        print("[py-service]", self.address_string(), fmt_ % args, flush=True)

    def _send(self, obj, code=200):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_OPTIONS(self):
        self.send_response(204)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Headers", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, OPTIONS")
        self.end_headers()

    def do_GET(self):
        u = urlparse(self.path)
        q = parse_qs(u.query)
        path = u.path.rstrip("/") or "/"
        try:
            if path == "/health":
                return self._send({"ok": True, "service": "shiguang-py-service", "port": PORT, "engine": "Python 3 + Pillow"})
            if path == "/dominant-color":
                f = (q.get("file") or [""])[0]
                if not f:
                    return self._send({"ok": False, "message": "缺少 file 参数"}, 400)
                return self._send(dominant_color(f))
            if path == "/recommend":
                pid = int((q.get("product_id") or ["0"])[0])
                uid_ = (q.get("user_id") or [None])[0]
                limit = int((q.get("limit") or ["6"])[0])
                if pid <= 0:
                    return self._send({"ok": False, "message": "缺少 product_id"}, 400)
                return self._send(recommend(pid, uid_, min(limit, 12)))
            return self._send({"ok": False, "message": "not found"}, 404)
        except FileNotFoundError as e:
            return self._send({"ok": False, "message": f"图片不存在: {e}"}, 404)
        except Exception as e:  # noqa
            return self._send({"ok": False, "message": str(e)}, 500)


if __name__ == "__main__":
    print(f"[shiguang-py-service] http://{HOST}:{PORT}  上传目录: {UPLOAD_DIR}", flush=True)
    ThreadingHTTPServer((HOST, PORT), Handler).serve_forever()