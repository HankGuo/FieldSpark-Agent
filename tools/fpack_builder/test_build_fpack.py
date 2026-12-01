#!/usr/bin/env python3
"""Unit and integration tests for build_fpack.py and curated field knowledge packs."""

import json
import os
import sqlite3
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from build_fpack import build_fpack, tokenize_for_index


REPO_ROOT = Path(__file__).resolve().parent


class TestBuildFpack(unittest.TestCase):
    def test_tokenize_for_index_handles_chinese_and_ascii(self) -> None:
        toks = tokenize_for_index("凤眼莲 Pontederia 叶柄膨大成葫芦状")
        self.assertIn("凤眼", toks)
        self.assertIn("眼莲", toks)
        self.assertIn("凤眼莲", toks)
        self.assertIn("pontederia", toks)
        self.assertIn("膨大", toks)

    def test_build_xinglong_lake_pack_and_query_recall(self) -> None:
        spec = REPO_ROOT / "packs_src" / "xinglong_lake_wetland.json"
        with tempfile.TemporaryDirectory() as tmp:
            out_fpack = Path(tmp) / "xinglong_lake_v1.fpack"
            build_fpack(spec, out_fpack)
            self.assertTrue(out_fpack.is_file())

            with zipfile.ZipFile(out_fpack, "r") as zf:
                names = set(zf.namelist())
                self.assertIn("manifest.json", names)
                self.assertIn("kb.db", names)
                manifest = json.loads(zf.read("manifest.json").decode("utf-8"))
                self.assertEqual(manifest["pack_id"], "xinglong_lake_wetland_v1")
                self.assertEqual(manifest["entry_count"], 18)
                self.assertTrue(len(manifest["db_sha256"]) == 64)

                zf.extract("kb.db", tmp)
                db_file = Path(tmp) / "kb.db"
                conn = sqlite3.connect(str(db_file))
                try:
                    # Query using visual cues for invasive apple snail eggs
                    q_tokens = tokenize_for_index("岸坡 粉红色 颗粒 卵块")
                    placeholders = ",".join("?" for _ in q_tokens)
                    rows = conn.execute(
                        f"""
                        SELECT e.id, e.name, SUM(t.weight) AS score
                        FROM entry_tokens t
                        JOIN entries e ON e.id = t.entry_id
                        WHERE t.token IN ({placeholders})
                        GROUP BY e.id
                        ORDER BY score DESC
                        LIMIT 3
                        """,
                        q_tokens,
                    ).fetchall()
                    self.assertGreater(len(rows), 0)
                    self.assertEqual(rows[0][0], "xl_pomacea_canaliculata")

                    # Query distinguishing water hyacinth vs pickerelweed
                    q_tokens2 = tokenize_for_index("叶柄膨大 浮囊 漂浮 水面")
                    placeholders2 = ",".join("?" for _ in q_tokens2)
                    rows2 = conn.execute(
                        f"""
                        SELECT e.id, e.name, SUM(t.weight) AS score
                        FROM entry_tokens t
                        JOIN entries e ON e.id = t.entry_id
                        WHERE t.token IN ({placeholders2})
                        GROUP BY e.id
                        ORDER BY score DESC
                        LIMIT 3
                        """,
                        q_tokens2,
                    ).fetchall()
                    self.assertEqual(rows2[0][0], "xl_eichhornia_crassipes")
                finally:
                    conn.close()

    def test_build_geology_pack(self) -> None:
        spec = REPO_ROOT / "packs_src" / "field_geology_basics.json"
        with tempfile.TemporaryDirectory() as tmp:
            out_fpack = Path(tmp) / "geology_v1.fpack"
            build_fpack(spec, out_fpack)
            with zipfile.ZipFile(out_fpack, "r") as zf:
                manifest = json.loads(zf.read("manifest.json").decode("utf-8"))
                self.assertEqual(manifest["entry_count"], 10)
                zf.extract("kb.db", tmp)
                conn = sqlite3.connect(str(Path(tmp) / "kb.db"))
                try:
                    q_tokens = tokenize_for_index("黑灰色 气孔 隐晶质")
                    placeholders = ",".join("?" for _ in q_tokens)
                    rows = conn.execute(
                        f"""
                        SELECT e.id, SUM(t.weight) AS score
                        FROM entry_tokens t
                        JOIN entries e ON e.id = t.entry_id
                        WHERE t.token IN ({placeholders})
                        GROUP BY e.id
                        ORDER BY score DESC
                        LIMIT 1
                        """,
                        q_tokens,
                    ).fetchall()
                    self.assertEqual(rows[0][0], "geo_basalt")
                finally:
                    conn.close()

    def test_build_forestry_invasive_quarantine_pack(self) -> None:
        spec = REPO_ROOT / "packs_src" / "forestry_invasive_quarantine.json"
        with tempfile.TemporaryDirectory() as tmp:
            out_fpack = Path(tmp) / "forestry_invasive_quarantine_v1.fpack"
            build_fpack(spec, out_fpack)
            with zipfile.ZipFile(out_fpack, "r") as zf:
                manifest = json.loads(zf.read("manifest.json").decode("utf-8"))
                self.assertEqual(manifest["pack_id"], "forestry_invasive_quarantine_v1")
                self.assertEqual(manifest["entry_count"], 12)
                zf.extract("kb.db", tmp)
                conn = sqlite3.connect(str(Path(tmp) / "kb.db"))
                try:
                    q_tokens = tokenize_for_index("隆起土丘 蜂窝状 红褐色 工蚁")
                    placeholders = ",".join("?" for _ in q_tokens)
                    rows = conn.execute(
                        f"""
                        SELECT e.id, SUM(t.weight) AS score
                        FROM entry_tokens t
                        JOIN entries e ON e.id = t.entry_id
                        WHERE t.token IN ({placeholders})
                        GROUP BY e.id
                        ORDER BY score DESC
                        LIMIT 1
                        """,
                        q_tokens,
                    ).fetchall()
                    self.assertEqual(rows[0][0], "inv_red_fire_ant")
                finally:
                    conn.close()


if __name__ == "__main__":
    unittest.main(verbosity=2)
