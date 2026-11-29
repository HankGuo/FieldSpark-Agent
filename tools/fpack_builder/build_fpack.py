#!/usr/bin/env python3
"""Compile domain field-survey knowledge JSON into a portable .fpack (ZIP) bundle.

Each .fpack archive contains:
  - manifest.json : metadata, version, entry count, and SHA-256 of kb.db
  - kb.db         : SQLite database with structured entries + CJK bigram token index
                    (uses standard B-Tree indexes so it runs on every Android/HarmonyOS
                    SQLite build without relying on optional FTS5 modules)
  - thumbs/       : reference thumbnails (provided photos or generated badge PNGs)
"""

from __future__ import annotations

import argparse
import hashlib
import json
import math
import re
import shutil
import sqlite3
import struct
import sys
import tempfile
import zipfile
import zlib
from datetime import datetime, timezone
from pathlib import Path
from typing import Any


SCHEMA_VERSION = "1.0"

_CJK_RUN_RE = re.compile(r"[\u4e00-\u9fff]+")
_ASCII_WORD_RE = re.compile(r"[a-z0-9_+-]{2,}", re.IGNORECASE)


def tokenize_for_index(text: str) -> list[str]:
    """Extract normalized CJK bigrams/full-runs and lowercase ASCII words."""
    if not text:
        return []
    tokens: list[str] = []
    seen: set[str] = set()

    def add(tok: str) -> None:
        t = tok.strip().lower()
        if t and t not in seen:
            seen.add(t)
            tokens.append(t)

    for run in _CJK_RUN_RE.findall(text):
        if len(run) == 1:
            add(run)
        else:
            if len(run) <= 12:
                add(run)
            for i in range(len(run) - 1):
                add(run[i : i + 2])
            if len(run) >= 3:
                for i in range(len(run) - 2):
                    add(run[i : i + 3])

    for word in _ASCII_WORD_RE.findall(text):
        add(word)

    return tokens


def _make_solid_badge_png(width: int, height: int, rgb: tuple[int, int, int]) -> bytes:
    """Create a tiny valid RGB PNG using only Python stdlib (no Pillow required)."""
    r, g, b = rgb
    border = (max(0, r - 35), max(0, g - 35), max(0, b - 35))
    accent = (min(255, r + 40), min(255, g + 40), min(255, b + 40))

    raw_rows = bytearray()
    for y in range(height):
        raw_rows.append(0)  # filter type 0
        is_border = y < 4 or y >= height - 4
        is_stripe = 14 <= y < 22
        for x in range(width):
            if is_border or x < 4 or x >= width - 4:
                raw_rows.extend(border)
            elif is_stripe:
                raw_rows.extend(accent)
            else:
                raw_rows.extend((r, g, b))

    def chunk(tag: bytes, data: bytes) -> bytes:
        crc = zlib.crc32(tag + data) & 0xFFFFFFFF
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    idat = zlib.compress(bytes(raw_rows), level=6)
    return (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", ihdr)
        + chunk(b"IDAT", idat)
        + chunk(b"IEND", b"")
    )


def _sop_badge_rgb(sop_level: str) -> tuple[int, int, int]:
    level = (sop_level or "ROUTINE").upper()
    if level == "ANOMALY_ALERT":
        return (196, 62, 54)
    if level == "MONITOR":
        return (207, 134, 34)
    return (38, 128, 88)


def _sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        while chunk := f.read(65536):
            h.update(chunk)
    return h.hexdigest()


def _validate_pack_spec(spec: dict[str, Any]) -> None:
    for req in ("pack_id", "title", "domain", "region", "version", "entries"):
        if req not in spec or not spec[req]:
            raise ValueError(f"Pack spec missing required field: {req}")
    if not isinstance(spec["entries"], list) or len(spec["entries"]) == 0:
        raise ValueError("Pack spec 'entries' must be a non-empty list")
    seen_ids: set[str] = set()
    for idx, entry in enumerate(spec["entries"]):
        for ereq in ("id", "name", "category", "visual_cues", "distinguish_rules", "recheck_prompt"):
            if not entry.get(ereq):
                raise ValueError(f"Entry[{idx}] missing required field: {ereq}")
        eid = str(entry["id"])
        if eid in seen_ids:
            raise ValueError(f"Duplicate entry id: {eid}")
        seen_ids.add(eid)


def build_fpack(spec_path: Path, out_path: Path, thumbs_dir: Path | None = None) -> Path:
    """Build a .fpack ZIP archive from a pack JSON spec."""
    spec = json.loads(spec_path.read_text(encoding="utf-8"))
    _validate_pack_spec(spec)

    out_path.parent.mkdir(parents=True, exist_ok=True)
    created_at = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

    with tempfile.TemporaryDirectory() as tmpdir_str:
        stage = Path(tmpdir_str)
        db_path = stage / "kb.db"
        thumb_stage = stage / "thumbs"
        thumb_stage.mkdir(parents=True, exist_ok=True)

        conn = sqlite3.connect(str(db_path))
        try:
            conn.execute("PRAGMA journal_mode=DELETE;")
            conn.execute(
                "CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)"
            )
            conn.execute(
                """
                CREATE TABLE entries (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    scientific_name TEXT NOT NULL,
                    category TEXT NOT NULL,
                    keywords TEXT NOT NULL,
                    visual_cues TEXT NOT NULL,
                    habitat TEXT NOT NULL,
                    distinguish_rules TEXT NOT NULL,
                    recheck_prompt TEXT NOT NULL,
                    confirm_choices_json TEXT NOT NULL,
                    sop_level TEXT NOT NULL,
                    sop_action TEXT NOT NULL,
                    required_fields_json TEXT NOT NULL,
                    thumb_rel_path TEXT NOT NULL
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE entry_tokens (
                    token TEXT NOT NULL,
                    entry_id TEXT NOT NULL,
                    weight REAL NOT NULL
                )
                """
            )
            conn.execute(
                "CREATE INDEX idx_entry_tokens_token ON entry_tokens(token)"
            )
            conn.execute(
                "CREATE INDEX idx_entry_tokens_entry ON entry_tokens(entry_id)"
            )

            meta_rows = [
                ("pack_id", str(spec["pack_id"])),
                ("title", str(spec["title"])),
                ("domain", str(spec["domain"])),
                ("region", str(spec["region"])),
                ("version", str(spec["version"])),
                ("created_at", created_at),
                ("schema_version", SCHEMA_VERSION),
            ]
            conn.executemany("INSERT INTO meta(key, value) VALUES(?, ?)", meta_rows)

            per_entry_tokens: list[tuple[str, dict[str, float]]] = []
            doc_freq: dict[str, int] = {}
            for entry in spec["entries"]:
                eid = str(entry["id"])
                name = str(entry["name"])
                sci_name = str(entry.get("scientific_name", ""))
                category = str(entry["category"])
                keywords = " ".join(entry.get("keywords", [])) if isinstance(entry.get("keywords"), list) else str(entry.get("keywords", ""))
                visual_cues = str(entry["visual_cues"])
                habitat = str(entry.get("habitat", ""))
                distinguish_rules = str(entry["distinguish_rules"])
                recheck_prompt = str(entry["recheck_prompt"])
                confirm_choices = json.dumps(entry.get("confirm_choices", []), ensure_ascii=False)
                sop_level = str(entry.get("sop_level", "ROUTINE")).upper()
                sop_action = str(entry.get("sop_action", "常规记录入库"))
                required_fields = json.dumps(
                    entry.get("required_fields", ["location_label", "evidence_photo"]),
                    ensure_ascii=False,
                )

                # Resolve thumbnail if provided, otherwise generate clean SOP badge PNG.
                thumb_rel = ""
                explicit_thumb = entry.get("thumb_file")
                if thumbs_dir and explicit_thumb:
                    src_img = thumbs_dir / str(explicit_thumb)
                    if src_img.is_file():
                        dest_name = f"{eid}{src_img.suffix.lower()}"
                        shutil.copy2(src_img, thumb_stage / dest_name)
                        thumb_rel = f"thumbs/{dest_name}"
                if not thumb_rel:
                    dest_name = f"{eid}.png"
                    png_bytes = _make_solid_badge_png(160, 120, _sop_badge_rgb(sop_level))
                    (thumb_stage / dest_name).write_bytes(png_bytes)
                    thumb_rel = f"thumbs/{dest_name}"

                conn.execute(
                    """
                    INSERT INTO entries(
                        id, name, scientific_name, category, keywords, visual_cues,
                        habitat, distinguish_rules, recheck_prompt, confirm_choices_json,
                        sop_level, sop_action, required_fields_json, thumb_rel_path
                    ) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        eid,
                        name,
                        sci_name,
                        category,
                        keywords,
                        visual_cues,
                        habitat,
                        distinguish_rules,
                        recheck_prompt,
                        confirm_choices,
                        sop_level,
                        sop_action,
                        required_fields,
                        thumb_rel,
                    ),
                )

                # Index only affirmative identity/morphology fields (omit distinguish_rules
                # because counter-examples mention look-alike species names).
                field_weights = [
                    (name, 3.0),
                    (sci_name, 2.5),
                    (keywords, 2.5),
                    (visual_cues, 2.0),
                    (category, 1.4),
                    (habitat, 0.9),
                ]
                aggregated: dict[str, float] = {}
                for field_text, weight in field_weights:
                    for tok in tokenize_for_index(field_text):
                        if weight > aggregated.get(tok, 0.0):
                            aggregated[tok] = weight
                for tok in aggregated:
                    doc_freq[tok] = doc_freq.get(tok, 0) + 1
                per_entry_tokens.append((eid, aggregated))

            n_entries = max(1, len(per_entry_tokens))
            norm_denom = math.log(1.0 + n_entries)
            token_rows: list[tuple[str, str, float]] = []
            for eid, aggregated in per_entry_tokens:
                for tok, base_w in aggregated.items():
                    df = doc_freq.get(tok, 1)
                    if n_entries >= 5 and df >= max(3, int(n_entries * 0.45)):
                        idf = 0.12
                    else:
                        idf = max(0.25, math.log(1.0 + (n_entries - df + 0.5) / (df + 0.5)) / norm_denom)
                    token_rows.append((tok, eid, round(base_w * idf, 4)))

            conn.executemany(
                "INSERT INTO entry_tokens(token, entry_id, weight) VALUES(?, ?, ?)",
                token_rows,
            )
            conn.commit()
        finally:
            conn.close()

        db_sha256 = _sha256_file(db_path)
        manifest = {
            "pack_id": str(spec["pack_id"]),
            "title": str(spec["title"]),
            "domain": str(spec["domain"]),
            "region": str(spec["region"]),
            "version": str(spec["version"]),
            "created_at": created_at,
            "schema_version": SCHEMA_VERSION,
            "entry_count": len(spec["entries"]),
            "db_sha256": db_sha256,
        }
        manifest_path = stage / "manifest.json"
        manifest_path.write_text(
            json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8"
        )

        with zipfile.ZipFile(out_path, "w", compression=zipfile.ZIP_DEFLATED) as zf:
            zf.write(manifest_path, arcname="manifest.json")
            zf.write(db_path, arcname="kb.db")
            for thumb in sorted(thumb_stage.iterdir()):
                if thumb.is_file():
                    zf.write(thumb, arcname=f"thumbs/{thumb.name}")

    return out_path


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Build .fpack offline field knowledge bundle")
    parser.add_argument("spec", type=Path, help="Path to pack JSON spec")
    parser.add_argument("-o", "--output", type=Path, required=True, help="Output .fpack file path")
    parser.add_argument("--thumbs-dir", type=Path, default=None, help="Optional directory containing reference photos")
    args = parser.parse_args(argv)

    built = build_fpack(args.spec, args.output, args.thumbs_dir)
    print(f"Built {built} ({built.stat().st_size} bytes)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
