#!/usr/bin/env python3
"""Generate every presentation of the TV Tools comparison from one dataset.

The only input a maintainer edits is docs/comparison/data.json (plus the two
templates beside this script for narrative text). Everything below is derived:

    docs/comparison/data.csv        flat export, one row per feature and app
    docs/comparison/sources.md      the evidence list
    README.md                       the section between the comparison markers
    docs/COMPARISON.md              the full comparison
    docs/branding/*.svg|png         comparison graphics
    docs/branding/reddit-carousel/  the Reddit carousel slides

Usage:
    python scripts/comparison/generate.py            # regenerate everything
    python scripts/comparison/generate.py --check    # validate + fail if stale
    python scripts/comparison/generate.py --no-png   # skip the Chrome render

PNG export uses a locally installed Chrome or Edge in headless mode. It is the
only optional dependency; the SVG sources are complete without it.
"""

from __future__ import annotations

import argparse
import csv
import json
import os
import re
import shutil
import subprocess
import sys
from datetime import date
from pathlib import Path
from xml.sax.saxutils import escape

ROOT = Path(__file__).resolve().parents[2]
DATA = ROOT / "docs" / "comparison" / "data.json"
CSV_OUT = ROOT / "docs" / "comparison" / "data.csv"
SOURCES_OUT = ROOT / "docs" / "comparison" / "sources.md"
README = ROOT / "README.md"
COMPARISON = ROOT / "docs" / "COMPARISON.md"
BRANDING = ROOT / "docs" / "branding"
CAROUSEL = BRANDING / "reddit-carousel"

README_START = "<!-- comparison:start -->"
README_END = "<!-- comparison:end -->"

VALID_STATUS = {
    "SUPPORTED": ("Yes", "\u25cf", "support"),
    "PARTIAL": ("Partial", "\u25d0", "partial"),
    "PREMIUM": ("Paid", "$", "premium"),
    "EXPERIMENTAL": ("Experimental", "\u25d1", "premium"),
    "BETA_ONLY": ("Beta only", "\u03b2", "premium"),
    "UNSUPPORTED": ("No", "\u25cb", "no"),
    "UNKNOWN": ("Unknown", "?", "unknown"),
    "NOT_APPLICABLE": ("n/a", "\u2013", "unknown"),
}

PALETTE = {
    "ink": "#171326",
    "muted": "#5B5568",
    "line": "#E2DCF0",
    "bg": "#FBF9FF",
    "panel": "#F3EFFB",
    "brand": "#5443B8",
    "brand_soft": "#C9BDF7",
    "support": "#146B4F",
    "support_bg": "#E2F3EB",
    "partial": "#7A4A00",
    "partial_bg": "#FBEDD4",
    "no": "#8C2F39",
    "no_bg": "#FBE6E8",
    "unknown": "#4A4556",
    "unknown_bg": "#ECE9F2",
    "premium": "#5A3A93",
    "premium_bg": "#EEE6FA",
}

FONT = "'Segoe UI', 'Helvetica Neue', Arial, sans-serif"
FONT_MONO = "'Cascadia Mono', 'Consolas', monospace"


# --------------------------------------------------------------------------
# dataset
# --------------------------------------------------------------------------


def load() -> dict:
    try:
        return json.loads(DATA.read_text(encoding="utf-8"))
    except FileNotFoundError:
        sys.exit(f"missing dataset: {DATA}")
    except json.JSONDecodeError as exc:
        sys.exit(f"data.json is not valid JSON: {exc}")


def fail(errors: list[str]) -> None:
    if errors:
        print("Validation failed:", file=sys.stderr)
        for e in errors:
            print(f"  - {e}", file=sys.stderr)
        sys.exit(1)


def validate(data: dict) -> None:
    errors: list[str] = []
    req_top = ["schemaVersion", "verificationDate", "apps", "categories", "sources", "features", "readmeRows"]
    for key in req_top:
        if key not in data:
            errors.append(f"top-level key missing: {key}")
    if errors:
        fail(errors)

    if data["schemaVersion"] != 1:
        errors.append(f"unsupported schemaVersion {data['schemaVersion']}")
    try:
        date.fromisoformat(data["verificationDate"])
    except ValueError:
        errors.append("verificationDate is not ISO YYYY-MM-DD")

    app_ids = [a.get("id") for a in data["apps"]]
    if len(app_ids) != len(set(app_ids)):
        errors.append("duplicate app id")
    for app in data["apps"]:
        for key in ("id", "name", "version", "released", "platforms", "price", "license", "url", "releaseUrl", "affiliation"):
            if not app.get(key):
                errors.append(f"app {app.get('id')}: missing {key}")
        try:
            date.fromisoformat(app.get("released", ""))
        except ValueError:
            errors.append(f"app {app.get('id')}: released is not ISO YYYY-MM-DD")

    cat_ids = [c.get("id") for c in data["categories"]]
    if len(cat_ids) != len(set(cat_ids)):
        errors.append("duplicate category id")
    for cat in data["categories"]:
        for key in ("id", "name", "intro"):
            if not cat.get(key):
                errors.append(f"category {cat.get('id')}: missing {key}")

    source_ids = [s.get("id") for s in data["sources"]]
    if len(source_ids) != len(set(source_ids)):
        errors.append("duplicate source id")
    for src in data["sources"]:
        for key in ("id", "title", "publisher", "url", "kind", "usedFor"):
            if not src.get(key):
                errors.append(f"source {src.get('id')}: missing {key}")
        if src.get("kind") not in ("Primary", "Secondary", "Community"):
            errors.append(f"source {src.get('id')}: kind must be Primary, Secondary or Community")

    feature_ids = [f.get("id") for f in data["features"]]
    if len(feature_ids) != len(set(feature_ids)):
        duplicates = {i for i in feature_ids if feature_ids.count(i) > 1}
        errors.append(f"duplicate feature id(s): {', '.join(sorted(duplicates))}")
    for feature in data["features"]:
        fid = feature.get("id", "<no id>")
        for key in ("id", "category", "name", "summary", "values", "verified"):
            if not feature.get(key):
                errors.append(f"feature {fid}: missing {key}")
        if feature.get("category") not in cat_ids:
            errors.append(f"feature {fid}: unknown category {feature.get('category')}")
        try:
            date.fromisoformat(feature.get("verified", ""))
        except ValueError:
            errors.append(f"feature {fid}: verified is not ISO YYYY-MM-DD")
        values = feature.get("values", {})
        if set(values) != set(app_ids):
            errors.append(f"feature {fid}: values must cover exactly {sorted(app_ids)}")
        for app_id, value in values.items():
            if value.get("status") not in VALID_STATUS:
                errors.append(f"feature {fid}/{app_id}: invalid status {value.get('status')!r}")
            if value.get("confidence") not in ("high", "medium", "low"):
                errors.append(f"feature {fid}/{app_id}: confidence must be high, medium or low")
            evidence = value.get("evidence") or []
            if not evidence:
                errors.append(f"feature {fid}/{app_id}: no evidence")
            for ref in evidence:
                if ref not in source_ids:
                    errors.append(f"feature {fid}/{app_id}: unknown evidence id {ref!r}")
            if not str(value.get("note", "")).strip():
                errors.append(f"feature {fid}/{app_id}: empty note")

    rows = data["readmeRows"]
    if not 8 <= len(rows) <= 15:
        errors.append(f"readmeRows must contain 8-15 rows, found {len(rows)}")
    if len(rows) != len(set(rows)):
        errors.append("readmeRows contains duplicates")
    for row in rows:
        if row not in feature_ids:
            errors.append(f"readmeRows references unknown feature {row!r}")

    # version consistency with the app itself
    gradle = ROOT / "app" / "build.gradle.kts"
    if gradle.exists():
        m = re.search(r'versionName\s*=\s*"([^"]+)"', gradle.read_text(encoding="utf-8"))
        tv = next((a for a in data["apps"] if a["id"] == "tv-tools"), None)
        if m and tv and m.group(1) != tv["version"]:
            errors.append(
                f"dataset says TV Tools {tv['version']} but app/build.gradle.kts says {m.group(1)}"
            )

    fail(errors)


def apps_by_id(data: dict) -> dict:
    return {a["id"]: a for a in data["apps"]}


def categories_by_id(data: dict) -> dict:
    return {c["id"]: c for c in data["categories"]}


def totals(data: dict) -> dict:
    counts = {s: 0 for s in VALID_STATUS}
    for feature in data["features"]:
        for value in feature["values"].values():
            counts[value["status"]] += 1
    return counts


# --------------------------------------------------------------------------
# markdown helpers
# --------------------------------------------------------------------------


def cell(text: str) -> str:
    return str(text).replace("|", "\\|").replace("\n", " ").strip()


def status_label(status: str) -> str:
    return VALID_STATUS[status][0]


def source_anchors(data: dict) -> dict:
    return {s["id"]: f"s{index + 1}" for index, s in enumerate(data["sources"])}


def evidence_refs(refs: list[str], anchors: dict) -> str:
    seen: list[str] = []
    for ref in refs:
        if ref not in seen:
            seen.append(ref)
    seen.sort(key=lambda ref: int(anchors[ref][1:]) if anchors[ref][1:].isdigit() else 0)
    return ", ".join(f"[{anchors[r]}](#{anchors[r]})" for r in seen)


def render_app_table(data: dict) -> str:
    lines = [
        "| App | Reviewed version | Platforms | Price | Licence |",
        "| --- | --- | --- | --- | --- |",
    ]
    for app in data["apps"]:
        lines.append(
            "| **{name}** | {version}<br><sub>{released}</sub> | {platforms} | {price}<br><sub>{note}</sub> | {licence} |".format(
                name=cell(app["name"]),
                version=cell(app["version"]),
                released=cell(app.get("releasedLabel") or f"released {app['released']}"),
                platforms=cell(app["platforms"]),
                price=cell(app["price"]),
                note=cell(app["pricingNote"]),
                licence=cell(app["license"]),
            )
        )
    return "\n".join(lines)


def render_category_tables(data: dict, collapsible: bool = False) -> str:
    anchors = source_anchors(data)
    apps = data["apps"]
    blocks: list[str] = []
    for index, cat in enumerate(data["categories"]):
        features = [f for f in data["features"] if f["category"] == cat["id"]]
        if not features:
            continue
        header = "| Feature | " + " | ".join(a["shortName"] for a in apps) + " |"
        divider = "| --- | " + " | ".join("---" for _ in apps) + " |"
        if collapsible:
            lines = [
                "<details" + (" open" if index == 0 else "") + ">",
                f"<summary><strong>{cell(cat['name'])}</strong> — {len(features)} features</summary>",
                "",
                cat["intro"],
                "",
                header,
                divider,
            ]
        else:
            lines = [f"### {cat['name']}", "", cat["intro"], "", header, divider]
        for feature in features:
            refs: list[str] = []
            cells: list[str] = []
            for app in apps:
                value = feature["values"][app["id"]]
                refs.extend(value["evidence"])
                label = status_label(value["status"])
                cells.append(f"**{label}** — {cell(value['note'])}")
            lines.append(
                f"| **{cell(feature['name'])}**<br><sub>{cell(feature['summary'])}<br>Evidence: {evidence_refs(refs, anchors)}</sub> "
                + "".join(f"| {c} " for c in cells)
                + "|"
            )
        if collapsible:
            lines += ["", "</details>"]
        blocks.append("\n".join(lines))
    return "\n\n".join(blocks)


def render_readme_full_table(data: dict) -> str:
    """Every row, natively rendered inside a <details> block in the README."""
    apps = data["apps"]
    lines = [
        "<details>",
        f"<summary><strong>See all {len(data['features'])} rows</strong> — the same dataset, in full</summary>",
        "",
        "The compact table above is a selection. Notes and evidence for every row are in the [full comparison](docs/COMPARISON.md).",
        "",
    ]
    for cat in data["categories"]:
        features = [f for f in data["features"] if f["category"] == cat["id"]]
        if not features:
            continue
        lines += [
            f"**{cell(cat['name'])}**",
            "",
            "| Feature | " + " | ".join(a["shortName"] for a in apps) + " |",
            "| --- | " + " | ".join(":---:" for _ in apps) + " |",
        ]
        for feature in features:
            cells = []
            for app in apps:
                value = feature["values"][app["id"]]
                cells.append(f"{VALID_STATUS[value['status']][1]} {status_label(value['status'])}")
            lines.append("| " + f"**{cell(feature['name'])}** | " + " | ".join(cells) + " |")
        lines.append("")
    lines += ["</details>"]
    return "\n".join(lines)


def render_readme_table(data: dict) -> str:
    apps = data["apps"]
    lookup = {f["id"]: f for f in data["features"]}
    header = "| Feature | " + " | ".join(f"[{a['shortName']}]({a['url']})" for a in apps) + " |"
    divider = "| --- | " + " | ".join(":---:" for _ in apps) + " |"
    lines = [header, divider]
    for fid in data["readmeRows"]:
        feature = lookup[fid]
        row = [f"**{cell(feature['name'])}**"]
        for app in apps:
            value = feature["values"][app["id"]]
            symbol = VALID_STATUS[value["status"]][1]
            row.append(f"{symbol} {status_label(value['status'])}")
        lines.append("| " + " | ".join(row) + " |")
    return "\n".join(lines)


def render_sources(data: dict, heading: str | None = "# Sources") -> str:
    anchors = source_anchors(data)
    lines = ([heading, ""] if heading else []) + [
        f"Evidence used by the comparison, last checked {data['verificationDate']}. This file is generated from `data.json`.",
        "",
        "| Ref | Source | Publisher | Type | Used for |",
        "| --- | --- | --- | --- | --- |",
    ]
    for src in data["sources"]:
        anchor = anchors[src["id"]]
        lines.append(
            f'| <a id="{anchor}"></a>[{anchor}] | [{cell(src["title"])}]({src["url"]}) | {cell(src["publisher"])} | {src["kind"]} | {cell(src["usedFor"])} |'
        )
    lines += [
        "",
        "Community posts and store reviews were read while preparing this comparison, but they are not used to support a feature row: they describe single devices rather than documented behaviour.",
        "",
    ]
    return "\n".join(lines)


def render_totals(data: dict) -> str:
    counts = totals(data)
    parts = [f"{counts[s]} {status_label(s)}" for s in VALID_STATUS if counts[s]]
    total = sum(counts.values())
    return (
        f"{len(data['features'])} features across {len(data['apps'])} apps, giving {total} feature-by-app records: "
        + ", ".join(parts)
        + ". Every record carries a status, a note and at least one evidence reference."
    )


# --------------------------------------------------------------------------
# SVG helpers
# --------------------------------------------------------------------------


def t(text: str, x: float, y: float, size: int, fill: str = PALETTE["ink"], weight: int = 400,
      anchor: str = "start", extra: str = "") -> str:
    return (
        f'<text x="{x:.1f}" y="{y:.1f}" font-family="{FONT}" font-size="{size}" '
        f'font-weight="{weight}" fill="{fill}" text-anchor="{anchor}"{extra}>{escape(str(text))}</text>'
    )


def wrap(text: str, max_chars: int) -> list[str]:
    words = str(text).split()
    lines: list[str] = []
    current = ""
    for word in words:
        candidate = f"{current} {word}".strip()
        if len(candidate) <= max_chars:
            current = candidate
        else:
            if current:
                lines.append(current)
            current = word
    if current:
        lines.append(current)
    return lines or [""]


def status_pill(status: str, x: float, y: float, size: int = 17) -> str:
    label, symbol, key = VALID_STATUS[status]
    text = f"{symbol} {label}"
    width = 22 + len(text) * (size * 0.56)
    fg = PALETTE[key]
    bg = PALETTE[f"{key}_bg"]
    return (
        f'<rect x="{x:.1f}" y="{y - size:.1f}" width="{width:.1f}" height="{size * 1.9:.1f}" rx="{size * 0.95:.1f}" fill="{bg}"/>'
        + t(text, x + 11, y + size * 0.42, size, fg, 600)
    )


def icon_href(target: Path, icon: Path) -> str:
    rel = os.path.relpath(icon, target.parent).replace("\\", "/")
    return rel


# --------------------------------------------------------------------------
# SVG documents
# --------------------------------------------------------------------------


def svg_shell(width: int, height: int, body: list[str], title: str) -> str:
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" '
        f'viewBox="0 0 {width} {height}" role="img" aria-label="{escape(title)}">'
        f"<title>{escape(title)}</title>"
        + "".join(body)
        + "</svg>\n"
    )


def header_block(data: dict, width: int, icon_rel: str, title: str, subtitle: str,
                 eyebrow: str = "") -> list[str]:
    parts = [
        f'<rect width="{width}" height="{width * 0 + 4}" fill="{PALETTE["brand"]}"/>',
        f'<image href="{icon_rel}" x="64" y="56" width="88" height="88"/>',
        t(title, 172, 104, 42, PALETTE["ink"], 700),
        t(subtitle, 172, 138, 20, PALETTE["muted"]),
    ]
    if eyebrow:
        parts.append(t(eyebrow, width - 64, 104, 18, PALETTE["muted"], 600, "end"))
    return parts


def build_summary_svg(data: dict, path: Path) -> tuple[int, int]:
    width, height = 1600, 1055
    apps = data["apps"]
    lookup = {f["id"]: f for f in data["features"]}
    body: list[str] = [f'<rect width="{width}" height="{height}" fill="{PALETTE["bg"]}"/>']
    body += header_block(
        data, width, icon_href(path, BRANDING / "tv-tools-icon.png"),
        "Android TV toolboxes compared",
        "TV Tools, atvTools and Tellyscope, checked against their own documentation",
        data["verificationDate"],
    )

    # app cards
    card_w, card_h, gap = 470, 132, 26
    x0 = 64
    for index, app in enumerate(apps):
        x = x0 + index * (card_w + gap)
        y = 180
        body.append(f'<rect x="{x}" y="{y}" width="{card_w}" height="{card_h}" rx="18" fill="#FFFFFF" stroke="{PALETTE["line"]}"/>')
        body.append(t(app["name"], x + 24, y + 40, 26, PALETTE["ink"], 700))
        body.append(t(app["version"], x + 24, y + 68, 18, PALETTE["brand"], 600))
        body.append(t(app["platforms"], x + 24, y + 92, 16, PALETTE["muted"]))
        body.append(t(app["price"], x + 24, y + 116, 16, PALETTE["muted"]))
        tag = "This app" if app["affiliation"] == "This repository" else "Independent"
        body.append(t(tag, x + card_w - 24, y + 40, 14, PALETTE["muted"], 600, "end"))

    # table
    top = 352
    col_x = [64, 486, 836, 1186]
    col_w = [422, 350, 350, 350]
    body.append(f'<rect x="64" y="{top}" width="1472" height="44" rx="10" fill="{PALETTE["panel"]}"/>')
    body.append(t("Feature", col_x[0] + 18, top + 29, 17, PALETTE["muted"], 700))
    for i, app in enumerate(apps, start=1):
        body.append(t(app["name"], col_x[i] + 18, top + 29, 17, PALETTE["muted"], 700))

    row_h = 41
    y = top + 44
    for index, fid in enumerate(data["readmeRows"]):
        feature = lookup[fid]
        category = categories_by_id(data)[feature["category"]]
        if index % 2 == 1:
            body.append(f'<rect x="64" y="{y}" width="1472" height="{row_h}" fill="#FFFFFF"/>')
        body.append(t(feature["name"], col_x[0] + 18, y + 21, 17, PALETTE["ink"], 600))
        body.append(t(category["name"], col_x[0] + 18, y + 37, 12, PALETTE["muted"]))
        for i, app in enumerate(apps, start=1):
            value = feature["values"][app["id"]]
            body.append(status_pill(value["status"], col_x[i] + 16, y + 15, 15))
        y += row_h

    body.append(f'<line x1="64" y1="{y + 8}" x2="1536" y2="{y + 8}" stroke="{PALETTE["line"]}"/>')

    # legend
    legend_y = y + 42
    body.append(t("Status", 64, legend_y - 8, 15, PALETTE["muted"], 700))
    lx = 64
    for status in ("SUPPORTED", "PARTIAL", "UNSUPPORTED", "UNKNOWN"):
        body.append(status_pill(status, lx, legend_y + 8, 14))
        lx += 210

    body.append(t("Unknown means the project's public documentation did not cover it, not that the feature is missing.", 64, legend_y + 46, 15, PALETTE["muted"]))
    body.append(t("TV Tools is developed by Avi, who maintains this comparison. atvTools and Tellyscope are independent projects.", 64, legend_y + 70, 15, PALETTE["muted"]))
    body.append(t(f"Version checked: TV Tools {apps[0]['version']} · atvTools {apps[1]['version']} · Tellyscope {apps[2]['version']} · {data['verificationDate']}", 64, legend_y + 94, 15, PALETTE["muted"]))

    path.write_text(svg_shell(width, height, body, "Android TV toolboxes compared"), encoding="utf-8")
    return width, height


def build_detailed_svg(data: dict, path: Path) -> tuple[int, int]:
    width = 1600
    margin = 64
    col_x = [margin, 576, 896, 1216]
    col_w = [512, 320, 320, 320]
    row_h = 32
    cat_h = 54

    total_rows = len(data["features"])
    height = 210 + len(data["categories"]) * cat_h + total_rows * row_h + 150

    body: list[str] = [f'<rect width="{width}" height="{height}" fill="{PALETTE["bg"]}"/>']
    body += header_block(
        data, width, icon_href(path, BRANDING / "tv-tools-icon.png"),
        "The full feature comparison",
        f"{total_rows} rows, every status backed by a source. Generated {data['verificationDate']}.",
        "docs/COMPARISON.md",
    )

    top = 170
    body.append(f'<rect x="{margin}" y="{top}" width="1472" height="40" rx="9" fill="{PALETTE["panel"]}"/>')
    body.append(t("Feature", col_x[0] + 16, top + 27, 16, PALETTE["muted"], 700))
    for i, app in enumerate(data["apps"], start=1):
        body.append(t(app["name"], col_x[i] + 16, top + 27, 16, PALETTE["muted"], 700))

    y = top + 40
    for cat in data["categories"]:
        features = [f for f in data["features"] if f["category"] == cat["id"]]
        if not features:
            continue
        body.append(f'<rect x="{margin}" y="{y}" width="1472" height="{cat_h}" fill="{PALETTE["brand"]}" fill-opacity="0.08"/>')
        body.append(t(cat["name"].upper(), col_x[0] + 16, y + 34, 16, PALETTE["brand"], 700))
        y += cat_h
        for feature in features:
            body.append(f'<line x1="{margin}" y1="{y}" x2="1536" y2="{y}" stroke="{PALETTE["line"]}" stroke-width="1"/>')
            body.append(t(feature["name"], col_x[0] + 16, y + 22, 16, PALETTE["ink"], 600))
            for i, app in enumerate(data["apps"], start=1):
                body.append(status_pill(feature["values"][app["id"]]["status"], col_x[i] + 14, y + 15, 14))
            y += row_h

    footer = y + 44
    body.append(t("Unknown means undocumented at the time of checking, not absent.", margin, footer, 15, PALETTE["muted"]))
    body.append(t(f"Sources: {len(data['sources'])} primary documents. Full notes and evidence: docs/COMPARISON.md", margin, footer + 24, 15, PALETTE["muted"]))
    body.append(t(f"TV Tools {data['apps'][0]['version']} · atvTools {data['apps'][1]['version']} · Tellyscope {data['apps'][2]['version']}", margin, footer + 48, 15, PALETTE["muted"]))
    body.append(t("Developer affiliation: TV Tools is developed by the maintainer of this comparison.", margin, footer + 72, 15, PALETTE["muted"]))

    path.write_text(svg_shell(width, height + 110, body, "Full Android TV toolbox comparison"), encoding="utf-8")
    return width, height + 110


REDDIT_ROWS = [
    "av.ios",
    "av.free",
    "av.no_ads",
    "av.open_source",
    "cn.rooms",
    "sc.mirror",
    "ap.split_bundles",
    "db.disable_only",
    "db.protected",
    "tw.shell",
]


def build_reddit_comparison_svg(data: dict, path: Path) -> tuple[int, int]:
    width, height = 1080, 1350
    lookup = {f["id"]: f for f in data["features"]}
    body: list[str] = [f'<rect width="{width}" height="{height}" fill="{PALETTE["bg"]}"/>']
    body.append(f'<image href="{icon_href(path, BRANDING / "tv-tools-icon.png")}" x="56" y="48" width="64" height="64"/>')
    body.append(t("TV Tools", 136, 78, 26, PALETTE["ink"], 700))
    body.append(t(data["verificationDate"], 1024, 78, 18, PALETTE["muted"], 600, "end"))
    body.append(t("Three Android TV toolboxes,", 56, 184, 46, PALETTE["ink"], 700))
    body.append(t("checked row by row", 56, 236, 46, PALETTE["ink"], 700))
    body.append(t("Every row links to the project's own documentation.", 56, 276, 20, PALETTE["muted"]))

    top = 324
    col_x = [56, 472, 676, 880]
    body.append(f'<rect x="56" y="{top}" width="968" height="52" rx="12" fill="{PALETTE["panel"]}"/>')
    body.append(t("Feature", col_x[0] + 16, top + 33, 18, PALETTE["muted"], 700))
    for i, app in enumerate(data["apps"], start=1):
        body.append(t(app["name"], col_x[i], top + 33, 18, PALETTE["muted"], 700))

    y = top + 52
    row_h = 74
    for index, fid in enumerate(REDDIT_ROWS):
        feature = lookup[fid]
        if index % 2 == 1:
            body.append(f'<rect x="56" y="{y}" width="968" height="{row_h}" fill="#FFFFFF"/>')
        body.append(t(feature["name"], col_x[0] + 16, y + 34, 18, PALETTE["ink"], 600))
        body.append(t(categories_by_id(data)[feature["category"]]["name"], col_x[0] + 16, y + 56, 14, PALETTE["muted"]))
        for i, app in enumerate(data["apps"], start=1):
            body.append(status_pill(feature["values"][app["id"]]["status"], col_x[i], y + 26, 15))
        y += row_h

    legend_y = y + 34
    lx = 56
    for status in ("SUPPORTED", "PARTIAL", "UNSUPPORTED", "UNKNOWN"):
        body.append(status_pill(status, lx, legend_y, 14))
        lx += 236

    body.append(t("Unknown = not documented by that project, not missing.", 56, legend_y + 46, 17, PALETTE["muted"]))
    body.append(t(f"TV Tools {data['apps'][0]['version']} · atvTools {data['apps'][1]['version']} · Tellyscope {data['apps'][2]['version']}", 56, legend_y + 76, 17, PALETTE["muted"]))
    body.append(t("TV Tools is made by the author of this graphic. Full comparison in the comments.", 56, legend_y + 106, 17, PALETTE["muted"]))

    path.write_text(svg_shell(width, height, body, "Android TV toolbox comparison for Reddit"), encoding="utf-8")
    return width, height


def build_release_svg(data: dict, path: Path) -> tuple[int, int]:
    width, height = 1080, 1350
    app = data["apps"][0]
    body: list[str] = [
        f'<rect width="{width}" height="{height}" fill="{PALETTE["bg"]}"/>',
        f'<image href="{icon_href(path, BRANDING / "tv-tools-icon.png")}" x="392" y="96" width="296" height="296"/>',
        t("TV Tools", 540, 462, 58, PALETTE["ink"], 700, "middle"),
        t(app["version"], 540, 528, 40, PALETTE["brand"], 700, "middle"),
        t("Translation and documentation release", 540, 580, 26, PALETTE["muted"], 400, "middle"),
        t("No features removed", 540, 616, 26, PALETTE["muted"], 400, "middle"),
    ]
    bullets = [
        "Every 2.2.5 string now translated into German, Hindi, Russian, Marathi, French and Spanish",
        "Older 2.2.0 screens translated into German, Spanish, French and Hindi",
        "Stable builds no longer mention the beta app in Android settings",
        "The Telegram link is shared by every language",
    ]
    y = 700
    for line in bullets:
        body.append(f'<circle cx="92" cy="{y - 8}" r="7" fill="{PALETTE["brand_soft"]}"/>')
        for i, part in enumerate(wrap(line, 54)):
            body.append(t(part, 118, y + i * 34, 24, PALETTE["ink"]))
        y += 34 * len(wrap(line, 54)) + 22

    body.append(f'<rect x="56" y="{y + 24}" width="968" height="112" rx="20" fill="{PALETTE["panel"]}"/>')
    body.append(t("Download the signed APK", 88, y + 70, 20, PALETTE["muted"], 600))
    body.append(t("github.com/Avithegod2010/TV-Tools/releases/tag/v2.2.6", 88, y + 106, 22, PALETTE["brand"], 600))
    body.append(t("Free · MIT · no ads · no tracking · Android 8.0+", 56, y + 182, 19, PALETTE["muted"]))
    body.append(t("Made by Avi. Feedback and corrections welcome.", 56, y + 214, 19, PALETTE["muted"]))

    path.write_text(svg_shell(width, height, body, "TV Tools 2.2.6 release announcement"), encoding="utf-8")
    return width, height


SLIDES = [
    {
        "file": "01-intro",
        "note": "One app for the remote, apps, files and maintenance. Nothing is installed on the TV.",
        "eyebrow": "1 / 6",
        "title": "Your TV, in your hand",
        "title_lines": ["Your TV,", "in your hand"],
        "body": "Control an Android TV, Google TV, Xiaomi TV or Fire TV over Wi-Fi. No root, no PC, no account.",
        "bullets": ["Remote, apps, files, shell and device info", "Works over your existing Wi-Fi", "Free, MIT, no ads or tracking"],
        "shot": "home-connect.jpg",
        "caption": "Home screen with the connected TV at a glance",
    },
    {
        "file": "02-remote",
        "note": "Layouts, skins and macros save per TV, then travel to another phone as text.",
        "eyebrow": "2 / 6",
        "title": "A remote that fits you",
        "title_lines": ["A remote", "that fits you"],
        "body": "D-pad, touchpad, pointer, gamepad, macros and per-TV layouts. Change the columns, pad size and quick keys.",
        "bullets": ["Seven remote skins, twelve app themes", "Live keyboard and voice typing", "48 dp keys and TalkBack labels"],
        "shot": "remote-dpad.jpg",
        "caption": "D-pad remote with quick keys",
    },
    {
        "file": "03-install-files",
        "note": "Stage, speed, ETA and a clear failure point when an install goes wrong.",
        "eyebrow": "3 / 6",
        "title": "Install apps, move files",
        "title_lines": ["Install apps,", "move files"],
        "body": "Send an APK, splits or an .apks/.xapk bundle, watch the stage and speed, and upload files to any folder.",
        "bullets": ["New, update or blocked downgrade before you start", "Back up TV apps and restore them later", "Multi-file and folder upload"],
        "shot": "upload-dialog.jpg",
        "caption": "Upload to TV, with the destination folder",
    },
    {
        "file": "04-apps-debloat",
        "note": "Debloat only disables built-in apps, and every change can be undone.",
        "eyebrow": "4 / 6",
        "title": "Apps and decluttering",
        "title_lines": ["Apps and", "decluttering"],
        "body": "Real icons, sizes and batch actions. Debloat with 529 per-model lists, disable-only, with undo and restore.",
        "bullets": ["Never uninstalls built-in apps", "Protected packages cannot be selected", "History per TV, restore all"],
        "shot": "apps.jpg",
        "caption": "Installed apps with search and filters",
    },
    {
        "file": "05-themes",
        "note": "Twelve themes, per-TV accents, and a look you can share as a block of text.",
        "eyebrow": "5 / 6",
        "title": "Make it yours",
        "title_lines": ["Make it yours"],
        "body": "Twelve themes, per-TV accent colours and a portable look you can share as text.",
        "bullets": ["Light, dark and AMOLED", "Text size, density and contrast", "Colour-blind-safe signals"],
        "shot": "settings.jpg",
        "caption": "Appearance settings and quick looks",
    },
    {
        "file": "06-links",
        "note": "2.2.5 added the features. 2.2.6 translated them and removed nothing.",
        "eyebrow": "6 / 6",
        "title": "Free and open source",
        "title_lines": ["Free and", "open source"],
        "body": "TV Tools 2.2.6 is a translation release. Features landed in 2.2.5. Download the signed APK from GitHub.",
        "bullets": ["github.com/Avithegod2010/TV-Tools", "Telegram: t.me/avithegod_github", "MIT licensed, corrections welcome"],
        "shot": "support.jpg",
        "caption": "Support, updates and project links",
    },
]


def build_slide_svg(data: dict, path: Path, slide: dict) -> tuple[int, int]:
    width, height = 1080, 1350
    body: list[str] = [f'<rect width="{width}" height="{height}" fill="{PALETTE["bg"]}"/>']
    body.append(f'<defs><clipPath id="shot"><rect x="588" y="188" width="432" height="960" rx="26"/></clipPath></defs>')
    body.append(f'<image href="{icon_href(path, BRANDING / "tv-tools-icon.png")}" x="56" y="52" width="56" height="56"/>')
    body.append(t("TV Tools", 128, 88, 24, PALETTE["ink"], 700))
    body.append(t(slide["eyebrow"], 1024, 88, 18, PALETTE["muted"], 600, "end"))

    y = 210
    for line in slide["title_lines"]:
        body.append(t(line, 56, y, 52, PALETTE["ink"], 700))
        y += 62
    y += 12
    for line in wrap(slide["body"], 34):
        body.append(t(line, 56, y, 22, PALETTE["muted"]))
        y += 32

    y += 28
    for bullet in slide["bullets"]:
        body.append(f'<circle cx="66" cy="{y - 7}" r="5" fill="{PALETTE["brand"]}"/>')
        for i, line in enumerate(wrap(bullet, 36)):
            body.append(t(line, 84, y + i * 28, 20, PALETTE["ink"]))
        y += 28 * len(wrap(bullet, 36)) + 18

    body.append(f'<rect x="56" y="880" width="6" height="104" rx="3" fill="{PALETTE["brand_soft"]}"/>')
    note_y = 918
    for line in wrap(slide["note"], 33):
        body.append(t(line, 84, note_y, 21, PALETTE["brand"], 600))
        note_y += 30

    shot = f'../../screenshots/{slide["shot"]}'
    body.append(f'<rect x="588" y="188" width="432" height="960" rx="26" fill="{PALETTE["panel"]}" stroke="{PALETTE["line"]}"/>')
    body.append(f'<image href="{shot}" x="588" y="188" width="432" height="960" preserveAspectRatio="xMidYMid slice" clip-path="url(#shot)"/>')
    body.append(t(slide["caption"], 588, 1180, 16, PALETTE["muted"]))

    body.append(f'<line x1="56" y1="1252" x2="1024" y2="1252" stroke="{PALETTE["line"]}"/>')
    body.append(t(f"TV Tools {data['apps'][0]['version']} · {data['verificationDate']}", 56, 1288, 17, PALETTE["muted"], 600))
    body.append(t("github.com/Avithegod2010/TV-Tools", 1024, 1288, 17, PALETTE["brand"], 600, "end"))
    body.append(t("Free · MIT · no ads · no tracking", 56, 1316, 15, PALETTE["muted"]))

    path.write_text(svg_shell(width, height, body, f"TV Tools carousel slide: {slide['title']}"), encoding="utf-8")
    return width, height


# --------------------------------------------------------------------------
# render + write
# --------------------------------------------------------------------------


def find_browser() -> str | None:
    candidates = [
        shutil.which("chrome"),
        shutil.which("google-chrome"),
        r"C:\Program Files\Google\Chrome\Application\chrome.exe",
        r"C:\Program Files (x86)\Google\Chrome\Application\chrome.exe",
        os.path.expandvars(r"%LOCALAPPDATA%\Google\Chrome\Application\chrome.exe"),
        r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
        r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
        "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
        "/usr/bin/google-chrome",
        "/usr/bin/chromium",
    ]
    for candidate in candidates:
        if candidate and Path(candidate).exists():
            return candidate
    return None


def render_png(browser: str, svg: Path, width: int, height: int) -> None:
    """Render one SVG at exactly its own size with headless Chrome.

    A throw-away profile keeps the export independent of any Chrome the user
    already has open, which would otherwise make headless mode attach to it and
    hang.
    """
    png = svg.with_suffix(".png")
    profile = ROOT / ".gradle" / "chrome-artifact-profile"
    profile.mkdir(parents=True, exist_ok=True)
    cmd = [
        browser,
        "--headless=new",
        "--disable-gpu",
        "--disable-extensions",
        "--hide-scrollbars",
        "--no-first-run",
        "--no-default-browser-check",
        f"--user-data-dir={profile}",
        "--force-device-scale-factor=1",
        f"--window-size={width},{height}",
        f"--screenshot={png}",
        svg.resolve().as_uri(),
    ]
    try:
        result = subprocess.run(cmd, capture_output=True, text=True, timeout=45)
    except subprocess.TimeoutExpired:
        raise RuntimeError(f"PNG export timed out for {svg.name}") from None
    if not png.exists():
        raise RuntimeError(f"PNG export failed for {svg.name}: {result.stderr.strip()[:400]}")
    if png.stat().st_size < 1000:
        raise RuntimeError(f"PNG export produced an empty image for {svg.name}")


def replace_readme_block(text: str, block: str) -> str:
    if README_START not in text or README_END not in text:
        sys.exit(
            "README.md is missing the comparison markers. Add:\n"
            f"  {README_START}\n  {README_END}\n"
            "where the comparison should appear."
        )
    start = text.index(README_START) + len(README_START)
    end = text.index(README_END)
    return text[:start] + "\n\n" + block.strip() + "\n\n" + text[end:]


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--check", action="store_true", help="validate and fail if generated files are stale")
    parser.add_argument("--no-png", action="store_true", help="regenerate SVG only, skip PNG export")
    args = parser.parse_args()

    data = load()
    validate(data)

    apps = apps_by_id(data)
    tmpl = (Path(__file__).parent / "comparison.md.tmpl").read_text(encoding="utf-8")
    readme_tmpl = (Path(__file__).parent / "readme-section.md.tmpl").read_text(encoding="utf-8")

    symbols = {
        "{{SYM_SUPPORTED}}": "\u25cf",
        "{{SYM_PARTIAL}}": "\u25d0",
        "{{SYM_UNSUPPORTED}}": "\u25cb",
        "{{SYM_UNKNOWN}}": "?",
        "{{SYM_PREMIUM}}": "$",
        "{{SYM_NA}}": "\u2013",
    }

    comparison = tmpl
    replacements = {
        "{{DATE}}": data["verificationDate"],
        "{{TV_VERSION}}": apps["tv-tools"]["version"],
        "{{ATV_VERSION}}": apps["atvtools"]["version"],
        "{{TEL_VERSION}}": apps["tellyscope"]["version"],
        "{{APP_TABLE}}": render_app_table(data),
        "{{CATEGORY_TABLES}}": render_category_tables(data, collapsible=True),
        "{{TOTALS}}": render_totals(data),
        "{{SOURCES}}": render_sources(data, heading=None),
    }
    for key, value in {**symbols, **replacements}.items():
        comparison = comparison.replace(key, value)

    readme_block = readme_tmpl
    for key, value in {
        "{{TABLE}}": render_readme_table(data),
        "{{FULL_TABLE}}": render_readme_full_table(data),
        "{{DATE}}": data["verificationDate"],
        "{{TV_VERSION}}": apps["tv-tools"]["version"],
        "{{ATV_VERSION}}": apps["atvtools"]["version"],
        "{{TEL_VERSION}}": apps["tellyscope"]["version"],
    }.items():
        readme_block = readme_block.replace(key, value)

    # CSV
    rows: list[dict] = []
    for feature in data["features"]:
        for app in data["apps"]:
            value = feature["values"][app["id"]]
            rows.append(
                {
                    "feature_id": feature["id"],
                    "category_id": feature["category"],
                    "category": categories_by_id(data)[feature["category"]]["name"],
                    "feature": feature["name"],
                    "summary": feature["summary"],
                    "app_id": app["id"],
                    "app": app["name"],
                    "status": value["status"],
                    "note": value["note"],
                    "evidence": " ".join(value["evidence"]),
                    "confidence": value["confidence"],
                    "verified": feature["verified"],
                }
            )

    class Buffer:
        def __init__(self) -> None:
            self.parts: list[str] = []

        def write(self, text: str) -> None:
            self.parts.append(text)

    buffer = Buffer()
    writer = csv.DictWriter(
        buffer,
        fieldnames=["feature_id", "category_id", "category", "feature", "summary", "app_id", "app", "status", "note", "evidence", "confidence", "verified"],
        lineterminator="\n",
    )
    writer.writeheader()
    writer.writerows(rows)
    csv_text = "".join(buffer.parts)

    sources_text = render_sources(data)
    readme_text = replace_readme_block(README.read_text(encoding="utf-8"), readme_block)

    # SVGs
    outputs: list[tuple[Path, str, int, int]] = []
    BRANDING.mkdir(parents=True, exist_ok=True)
    CAROUSEL.mkdir(parents=True, exist_ok=True)

    svg_builders = [
        (BRANDING / "comparison.svg", build_summary_svg),
        (BRANDING / "comparison-detailed.svg", build_detailed_svg),
        (BRANDING / "reddit-comparison.svg", build_reddit_comparison_svg),
        (BRANDING / "reddit-release-announcement.svg", build_release_svg),
    ]
    for path, builder in svg_builders:
        width, height = builder(data, path)
        outputs.append((path, path.read_text(encoding="utf-8"), width, height))

    for slide in SLIDES:
        path = CAROUSEL / f"{slide['file']}.svg"
        width, height = build_slide_svg(data, path, slide)
        outputs.append((path, path.read_text(encoding="utf-8"), width, height))

    if args.check:
        stale: list[str] = []
        if CSV_OUT.read_text(encoding="utf-8") != csv_text:
            stale.append(str(CSV_OUT.relative_to(ROOT)))
        if SOURCES_OUT.read_text(encoding="utf-8") != sources_text:
            stale.append(str(SOURCES_OUT.relative_to(ROOT)))
        if README.read_text(encoding="utf-8") != readme_text:
            stale.append(str(README.relative_to(ROOT)))
        for path, text, _w, _h in outputs:
            if not path.exists() or path.read_text(encoding="utf-8") != text:
                stale.append(str(path.relative_to(ROOT)))
        if stale:
            print("Generated files are stale. Run: python scripts/comparison/generate.py", file=sys.stderr)
            for item in stale:
                print(f"  - {item}", file=sys.stderr)
            sys.exit(1)
        print(f"OK: {len(data['features'])} features, {len(rows)} records, all outputs current.")
        return

    CSV_OUT.write_text(csv_text, encoding="utf-8")
    SOURCES_OUT.write_text(sources_text, encoding="utf-8")
    README.write_text(readme_text, encoding="utf-8")
    COMPARISON.write_text(comparison, encoding="utf-8")

    browser = None if args.no_png else find_browser()
    if not args.no_png and not browser:
        print("warning: Chrome/Edge not found; SVG written, PNG skipped", file=sys.stderr)

    for path, _text, width, height in outputs:
        if browser:
            try:
                render_png(browser, path, width, height)
            except Exception as exc:  # noqa: BLE001
                print(f"warning: {exc}", file=sys.stderr)

    print(f"Generated {len(data['features'])} features, {len(rows)} records, {len(outputs)} graphics.")
    print(f"  {CSV_OUT.relative_to(ROOT)}")
    print(f"  {SOURCES_OUT.relative_to(ROOT)}")
    print(f"  {COMPARISON.relative_to(ROOT)}")
    print(f"  {README.relative_to(ROOT)}")
    print(f"  {BRANDING.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
