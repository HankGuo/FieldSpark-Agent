# Contributing to FieldSpark Agent

Thank you for helping improve offline, on-device field-survey tooling.

## Scope of this repository

This repository is mostly a **derivative work**: the cross-platform app shells,
the on-device inference pipeline and the MiniCPM-V / MiniCPM-OCR integration
come from `OpenBMB/MiniCPM-V-Apps`, and the multimodal runtime comes from
`tc-mb/llama.cpp-omni`. See [NOTICE](./NOTICE) for the exact origins and
[docs/UPSTREAM_README.md](./docs/UPSTREAM_README.md) for the retained upstream
documentation.

**First-party code lives in two places:**

| Path | What it is |
|---|---|
| `tools/fpack_builder/` | Compiles curated field knowledge JSON into signed, queryable `.fpack` bundles. Pure standard library. |
| `scripts/qnn/` | ONNX export and NPU-vs-CPU verification for the ViT-OCR4X vision tower. |

Changes under `MiniCPM-V-demo*` or `llama.cpp-omni/` are upstream changes: keep
them minimal, and open the corresponding PR upstream rather than only here.

## Development workflow

1. Edit a knowledge pack spec in `tools/fpack_builder/packs_src/*.json`.
2. Build and inspect the bundle:
   ```bash
   python3 tools/fpack_builder/build_fpack.py \
     tools/fpack_builder/packs_src/xinglong_lake_wetland.json \
     -o /tmp/xinglong_lake.fpack
   ```
3. Run the tests:
   ```bash
   python3 tools/fpack_builder/test_build_fpack.py
   ```
4. For a new species entry, add a distinguishing rule and a re-check prompt.
   An entry without `distinguish_rules` and `recheck_prompt` will be rejected
   by the spec validator.

## Continuous integration

CI runs on every push and pull request:

| Job | What it does |
|---|---|
| `Knowledge pack builder (Python)` | Runs the packer unit and integration tests — CJK tokenisation, spec validation, badge generation, manifest checksum integrity, and query recall over the curated packs. |
| `Syntax check` | Compiles every first-party Python file so a syntax error cannot break the on-device pipeline unnoticed. |

Both jobs need nothing beyond the standard library, so they run on any runner
and on an air-gapped machine.

## Design rules

- **Offline is the point.** Nothing in the first-party code may require a
  network call. The packs are shipped, not fetched.
- **Stdlib only.** `tools/` and `scripts/` deliberately avoid third-party
  packages so the tools run on a phone without a package install step. Keep it
  that way.
- **The manifest digest is a contract.** `db_sha256` must describe the `kb.db`
  that actually ships in the archive; a device relies on it to detect a
  corrupted bundle.
- **Distinguishing rules are mandatory.** An entry that cannot be told apart
  from a look-alike species does not belong in a field pack.
- **Never weaken a test to make a build pass.**

## Commit messages

Use conventional prefixes, e.g. `feat:`, `fix:`, `docs:`, `test:`, `refactor:`.
One logical change per commit.

## Reporting security issues

Please open a private security advisory rather than a public issue — see
[SECURITY.md](./SECURITY.md).

## License

MIT — see [LICENSE](./LICENSE). Keep [NOTICE](./NOTICE) accurate when you add
or move upstream material.
