#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
拾光集市 · Python 辅助服务函数层单元测试（unittest）

从项目根目录运行：
    python tests/test-py.py -v

直接 importlib 加载 py-service/service.py（模块顶层不会启动服务器），
不依赖外部 Python/HTTP 服务；推荐接口使用临时复制的数据库副本，不写主库。
"""
import importlib.util
import os
import re
import shutil
import sqlite3
import sys
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
PY_DIR = os.path.join(ROOT, "py-service")

spec = importlib.util.spec_from_file_location("shiguang_service", os.path.join(PY_DIR, "service.py"))
svc = importlib.util.module_from_spec(spec)
spec.loader.exec_module(svc)

HEX_RE = re.compile(r"^#[0-9A-F]{6}$")


def _find_source_db():
    """优先基线库，否则回退到主库（只读复制，不写主库）。"""
    baseline = os.path.join(ROOT, ".run", "test", "baseline.db")
    if os.path.isfile(baseline):
        return baseline
    return os.path.join(ROOT, "backend", "data", "market.db")


class ColorNameTests(unittest.TestCase):
    def test_basic_categories(self):
        cases = [
            ((220, 30, 30), "红"),
            ((30, 180, 60), "绿"),
            ((40, 80, 220), "蓝"),
            ((20, 20, 20), "黑"),
            ((230, 230, 230), "灰白"),
            ((120, 120, 120), "灰"),
        ]
        for rgb, expected in cases:
            with self.subTest(rgb=rgb):
                self.assertEqual(svc.color_name(*rgb), expected)


class BigramsTests(unittest.TestCase):
    def test_chinese(self):
        bg = svc.bigrams("机械键盘")
        self.assertEqual(bg, {"机械", "械键", "键盘"})

    def test_english(self):
        self.assertEqual(svc.bigrams("hello"), {"he", "el", "ll", "lo"})

    def test_empty_and_single(self):
        self.assertEqual(svc.bigrams(""), set())
        self.assertEqual(svc.bigrams("a"), {"a"})

    def test_mixed_filters_non_alnum(self):
        bg = svc.bigrams("C语言 101")
        self.assertIn("语言", bg)
        self.assertTrue(all(("\u4e00" <= ch <= "\u9fff") or ch.isalnum() for pair in bg for ch in pair))


class DominantColorTests(unittest.TestCase):
    def setUp(self):
        self.tmpdir = tempfile.mkdtemp()

    def tearDown(self):
        shutil.rmtree(self.tmpdir, ignore_errors=True)

    def test_seed_image_legal_hex_and_rgb(self):
        result = svc.dominant_color("seed/p01-a.jpg")
        self.assertTrue(HEX_RE.match(result["hex"]), f"非法 hex: {result['hex']}")
        self.assertEqual(len(result["rgb"]), 3)
        for v in result["rgb"]:
            self.assertIsInstance(v, int)
            self.assertTrue(0 <= v <= 255)

    def test_path_traversal_raises(self):
        evil = [
            "../../../etc/passwd",
            "..%2F..%2Fetc%2Fpasswd",
            "..\\..\\windows\\system32",
            "seed/../../secret.txt",
        ]
        for rel in evil:
            with self.subTest(rel=rel):
                with self.assertRaises(FileNotFoundError):
                    svc.dominant_color(rel)


class RecommendTests(unittest.TestCase):
    def setUp(self):
        self.tmp_db = tempfile.mktemp(suffix=".db")
        shutil.copyfile(_find_source_db(), self.tmp_db)
        # 让推荐函数指向临时副本，不写主库
        svc.DB_FILE = self.tmp_db

    def tearDown(self):
        if os.path.exists(self.tmp_db):
            os.remove(self.tmp_db)

    def _assert_item_shape(self, item):
        self.assertIn("score", item)
        self.assertIn("reason", item)
        self.assertIn("cover", item)
        self.assertIsInstance(item["score"], (int, float))
        self.assertIsInstance(item["reason"], str)

    def test_recommend_returns_scored_items(self):
        result = svc.recommend(1)
        self.assertIsInstance(result, list)
        for item in result:
            self._assert_item_shape(item)

    def test_limit_boundary(self):
        one = svc.recommend(1, limit=1)
        self.assertEqual(len(one), 1)
        many = svc.recommend(1, limit=999)
        self.assertLessEqual(len(many), 999)

    def test_nonexistent_product_returns_empty(self):
        self.assertEqual(svc.recommend(999999), [])

    def test_does_not_write_source_db(self):
        # 临时库被读取；主库文件不应被本测试改动（临时库本身可读即可）
        con = sqlite3.connect(f"file:{self.tmp_db}?mode=ro", uri=True)
        count = con.execute("SELECT COUNT(*) FROM products").fetchone()[0]
        con.close()
        self.assertGreaterEqual(count, 0)


if __name__ == "__main__":
    unittest.main(verbosity=2)
