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
from build_fpack import (
    _make_solid_badge_png,
    _sop_badge_rgb,
    _validate_pack_spec,
    build_fpack,
    tokenize_for_index,
)


REPO_ROOT = Path(__file__).resolve().parent


class TestBuildFpack(unittest.TestCase):
    def test_tokenize_for_index_handles_chinese_and_ascii(self) -> None:
        toks = tokenize_for_index("凤眼莲 Pontederia 叶柄膨大成葫芦状")
        self.assertIn("凤眼", toks)
        self.assertIn("眼莲", toks)
        self.assertIn("凤眼莲", toks)
        self.assertIn("pontederia", toks)
        self.assertIn("膨大", toks)

    def test_tokenize_for_index_returns_empty_for_blank_input(self) -> None:
        # Empty / whitespace-only text must yield no tokens at all: the index
        # builder feeds these straight into the SQLite token table, and an
        # empty token would create a junk row that every query joins against.
        self.assertEqual(tokenize_for_index(""), [])
        self.assertEqual(tokenize_for_index("   "), [])
        self.assertEqual(tokenize_for_index("\n\t"), [])

    def test_tokenize_for_index_emits_bigrams_and_trigrams_for_cjk(self) -> None:
        # A multi-character CJK run must produce the whole run (when short
        # enough) plus its bigrams, and the trigrams of that run. This is what
        # lets a field query match a species name the technician only partly
        # remembered.
        toks = tokenize_for_index("凤眼莲")
        self.assertIn("凤眼莲", toks)
        self.assertIn("凤眼", toks)
        self.assertIn("眼莲", toks)
        # Trigrams of "凤眼莲" are "凤眼莲" and "眼莲", both already present
        # as the full run / a bigram, so the token list stays de-duplicated.
        self.assertEqual(len(toks), len(set(toks)))
        # A longer run surfaces a distinct trigram.
        self.assertIn("凤眼莲叶", tokenize_for_index("凤眼莲叶"))
        self.assertIn("眼莲叶", tokenize_for_index("凤眼莲叶"))

    def test_tokenize_for_index_deduplicates_and_lowercases(self) -> None:
        # Tokens are lowercased and de-duplicated: the same word appearing
        # twice must not double-count its weight in the IDF pass.
        toks = tokenize_for_index("Basalt BASALT basalt")
        self.assertEqual(toks.count("basalt"), 1)

    def test_tokenize_for_index_keeps_single_cjk_character(self) -> None:
        # A one-character CJK run has no bigram, so the character itself is
        # the only token — dropping it would make single-character species
        # names unsearchable.
        self.assertIn("莲", tokenize_for_index("莲"))

    def test_validate_pack_spec_rejects_missing_required_fields(self) -> None:
        # The spec validator is the gate that stops a malformed pack from
        # producing a bundle with silently missing metadata.
        with self.assertRaises(ValueError) as ctx:
            _validate_pack_spec({"title": "x", "domain": "y", "region": "z", "version": "1", "entries": [{}]})
        self.assertIn("pack_id", str(ctx.exception))

        with self.assertRaises(ValueError):
            _validate_pack_spec({"pack_id": "p", "title": "x", "domain": "y", "region": "z", "version": "1", "entries": []})

    def test_validate_pack_spec_rejects_duplicate_entry_ids(self) -> None:
        entry = {
            "id": "dup",
            "name": "n",
            "category": "c",
            "visual_cues": "v",
            "distinguish_rules": "d",
            "recheck_prompt": "r",
        }
        spec = {
            "pack_id": "p",
            "title": "x",
            "domain": "y",
            "region": "z",
            "version": "1",
            "entries": [entry, dict(entry)],
        }
        with self.assertRaises(ValueError) as ctx:
            _validate_pack_spec(spec)
        self.assertIn("Duplicate", str(ctx.exception))

    def test_sop_badge_rgb_maps_sop_levels_to_distinct_colours(self) -> None:
        # SOP level drives the generated badge colour, so a technician can
        # tell a routine record from an alert at a glance.
        routine = _sop_badge_rgb("ROUTINE")
        monitor = _sop_badge_rgb("MONITOR")
        alert = _sop_badge_rgb("ANOMALY_ALERT")
        self.assertNotEqual(routine, monitor)
        self.assertNotEqual(routine, alert)
        self.assertNotEqual(monitor, alert)
        # An unset level must fall back to the routine colour rather than crash.
        self.assertEqual(_sop_badge_rgb(""), routine)

    def test_generated_badge_is_a_valid_png(self) -> None:
        # The badge generator is hand-rolled stdlib PNG encoding (no Pillow on
        # device), so its output must actually decode as a PNG.
        png = _make_solid_badge_png(16, 12, (10, 20, 30))
        self.assertTrue(png.startswith(b"\x89PNG\r\n\x1a\n"))
        self.assertIn(b"IHDR", png[:32])
        self.assertTrue(png.rstrip().endswith(b"IEND\xaeB`\x82"))

    def test_built_pack_manifest_checksum_matches_archive_contents(self) -> None:
        # The manifest carries db_sha256 so a device can detect a corrupted
        # bundle. Assert the recorded digest is a real SHA-256 of the kb.db
        # that actually ships inside the archive.
        import hashlib

        spec = REPO_ROOT / "packs_src" / "field_geology_basics.json"
        with tempfile.TemporaryDirectory() as tmp:
            out_fpack = Path(tmp) / "pack.fpack"
            build_fpack(spec, out_fpack)
            with zipfile.ZipFile(out_fpack, "r") as zf:
                manifest = json.loads(zf.read("manifest.json").decode("utf-8"))
                db_bytes = zf.read("kb.db")
                names = set(zf.namelist())
            self.assertEqual(manifest["db_sha256"], hashlib.sha256(db_bytes).hexdigest())
            # Every entry must ship a thumbnail, either supplied or generated.
            self.assertTrue(any(n.startswith("thumbs/") for n in names))

    def test_all_pack_specs_build_successfully(self) -> None:
        # Every curated pack must compile; a broken spec would only surface
        # on a device at field time otherwise.
        specs = sorted((REPO_ROOT / "packs_src").glob("*.json"))
        self.assertGreaterEqual(len(specs), 3)
        for spec in specs:
            with self.subTest(spec=spec.name):
                with tempfile.TemporaryDirectory() as tmp:
                    out_fpack = Path(tmp) / "pack.fpack"
                    build_fpack(spec, out_fpack)
                    with zipfile.ZipFile(out_fpack, "r") as zf:
                        manifest = json.loads(zf.read("manifest.json").decode("utf-8"))
                    self.assertEqual(manifest["entry_count"], len(json.loads(spec.read_text(encoding="utf-8"))["entries"]))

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
