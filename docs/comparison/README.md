# Comparison dataset — maintainer guide

This folder is the single source of truth for the TV Tools / atvTools / Tellyscope comparison. Nothing else in the repository stores feature statuses.

## What is here

| File | Role | Edited by hand? |
| --- | --- | --- |
| `data.json` | The dataset: apps, categories, 80 features, 240 status records, evidence references, reviewed versions. | **Yes — this is the only file you normally edit.** |
| `data.csv` | Flat export for spreadsheets and diffing. | No, generated. |
| `sources.md` | The evidence list with stable `s1`, `s2`… anchors. | No, generated from `sources` in `data.json`. |

Generated elsewhere:

| File | Comes from |
| --- | --- |
| `README.md` → "Compare Android TV toolboxes" | `data.json` + `scripts/comparison/readme-section.md.tmpl` |
| `docs/COMPARISON.md` | `data.json` + `scripts/comparison/comparison.md.tmpl` |
| `docs/branding/comparison.svg/.png` | `data.json` (summary rows) |
| `docs/branding/comparison-detailed.svg/.png` | `data.json` (all rows) |
| `docs/branding/reddit-comparison.svg/.png` | `data.json` (Reddit rows) |
| `docs/branding/reddit-release-announcement.svg/.png` | `data.json` + release notes |
| `docs/branding/reddit-carousel/01…06.svg/.png` | `data.json` + `SLIDES` in the generator |

## The rules the dataset enforces

- `SUPPORTED` — the project documents it for the editions listed.
- `PARTIAL` — it exists with a real limitation (another platform, narrower scope, extra step).
- `PREMIUM` — it needs a paid unlock.
- `EXPERIMENTAL` / `BETA_ONLY` — only when the project says so.
- `UNSUPPORTED` — the project's own material establishes it is absent.
- `UNKNOWN` — public documentation did not cover it. **Never use this for "probably missing".**
- `NOT_APPLICABLE` — the row does not apply to that app at all.

Documentation silence is `UNKNOWN`, never `UNSUPPORTED`. A feature available on one platform only is `PARTIAL`.

## Update a feature

1. Find the feature by `id` in `docs/comparison/data.json`.
2. Change `values.<app>.status`, `note`, `evidence` and `confidence` as needed.
3. Set the feature's `verified` date to the day you checked it.
4. Run the generator (below).

```json
{
  "id": "db.disable_only",
  "category": "debloat",
  "name": "Disable built-in apps, never uninstall",
  "summary": "Built-in apps can only be turned off, so they can come back.",
  "values": {
    "tv-tools": {
      "status": "SUPPORTED",
      "note": "Only pm disable-user is used for built-in apps.",
      "evidence": ["tv-debloat-doc"],
      "confidence": "high"
    }
  },
  "verified": "2026-12-07"
}
```

`confidence` is `high` (explicit statement), `medium` (implied by a source or a platform limitation), or `low` (only used with `UNKNOWN`).

## Add an evidence source

1. Append to `sources` in `data.json`:

   ```json
   {
     "id": "tel-play",
     "title": "Tellyscope on Google Play",
     "publisher": "Google",
     "url": "https://play.google.com/store/apps/details?id=app.tellyscope",
     "kind": "Primary",
     "usedFor": "Store price and listing details."
   }
   ```

2. Reference `"tel-play"` from the affected `evidence` arrays.
3. Regenerate. Source numbers (`s1`…`sn`) follow array order, so links update themselves.

Use `kind` `Primary` for the project's own docs, store listing or source; `Secondary` for press; `Community` for forum posts. Community posts are not used to support a feature row.

## Bump a version or the verification date

1. In `apps`, update `version`, `released` (and `releasedLabel` when the platforms ship on different dates).
2. Update `verificationDate` at the top of `data.json`.
3. If TV Tools' own version changed, `app/build.gradle.kts` must agree — the validator fails if it does not.
4. Re-check any row whose note names the old version. Regenerate.

## Regenerate everything

```bash
python scripts/comparison/generate.py           # data, docs, SVG and PNG
python scripts/comparison/generate.py --no-png  # skip PNG export
python scripts/comparison/generate.py --check   # validate and fail if anything is stale
```

PNG export needs Chrome or Edge installed; it is the only optional dependency. The SVGs are complete without it. On a machine without a browser, use `--no-png` and export the SVGs elsewhere.

## What not to edit by hand

Everything between these markers in `README.md` is owned by the generator:

```
<!-- comparison:start -->
<!-- comparison:end -->
```

The markers themselves must stay. If they are missing, the generator refuses to run rather than guessing where to write. Text outside the markers is yours.

`docs/COMPARISON.md`, `docs/comparison/data.csv`, `docs/comparison/sources.md` and the graphics are overwritten on every run.

## Choose the README rows

`readmeRows` in `data.json` lists the 8–15 feature IDs shown in the compact README table. Order matters. Keep the selection balanced: it is a summary, not a victory lap.

## Validate before opening a pull request

`--check` covers: JSON parsing, required fields, unique IDs, valid statuses, evidence references that exist, version agreement with `app/build.gradle.kts`, README row count, and whether every generated file matches its source.

After regenerating, also confirm:

- `docs/comparison/data.csv` has one row per feature per app (240 today).
- The SVGs open in a browser and the PNGs are the expected size.
- The README table renders on GitHub mobile.
