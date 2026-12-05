# Security Policy

FieldSpark Agent (野巡智脑) is an **offline, on-device field-survey assistant**.
It runs on the technician's own phone, keeps its knowledge packs on local
storage, and never requires a cloud backend.

## Supported versions

| Version | Supported |
|---|---|
| `main` (latest release) | ✅ |
| Older commits | ❌ |

## Reporting a vulnerability

Please open a **private security advisory** on GitHub (Security → Report a
vulnerability) rather than a public issue. Include the reproduction path and
the commit you tested.

You can expect an acknowledgement within 72 hours and an assessment within 7
days.

## Scope and threat model

This is a single-user, offline tool. Its assets are: the field knowledge packs
(`.fpack`), the on-device model weights, and the survey records and photos the
technician captures in the field.

In scope:

- **Path traversal in the pack loader** — a crafted `.fpack` or pack spec that
  writes outside its target directory, or that extracts a path such as
  `../../etc/...`.
- **Corrupted-pack acceptance** — the manifest carries `db_sha256`, and a pack
  whose archive contents do not match the recorded digest must be rejected
  before its entries are trusted.
- **SQL injection in the token index** — the query builder interpolates
  user-supplied tokens; it must stay parameterised.
- **Command injection** in any path that shells out (`scripts/qnn/convert`,
  `scripts/qnn/verify`, the `colab`-style session commands).
- **Privacy leaks in field data** — survey records, GPS coordinates, or photos
  of protected species leaving the device without an explicit export action.
  See [PRIVACY.md](./PRIVACY.md) for the data-handling commitments.

Out of scope:

- Vulnerabilities in the upstream projects this repository derives from
  (`OpenBMB/MiniCPM-V-Apps`, `tc-mb/llama.cpp-omni`). Report those upstream —
  see [NOTICE](./NOTICE) for the exact origins. A defect in upstream code is
  still worth telling us about, but the fix belongs there.
- Model accuracy or species-identification quality. These are research
  findings, not security issues; open a normal issue instead.
- Physical attacks on a rooted or jailbroken device.

## First-party vs upstream code

Only the code under `tools/` and `scripts/` is first-party. Everything under
`MiniCPM-V-demo*` and `llama.cpp-omni/` is upstream and keeps its original
licence and security posture. When filing a report, please state which tree
the problem lives in.

## Supported Python versions

`3.9` – `3.15`. The packer and the QNN scripts are pure standard library — no
third-party packages are required, which keeps the dependency surface at zero.
