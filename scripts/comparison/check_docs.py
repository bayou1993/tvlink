#!/usr/bin/env python3
"""Check relative links, anchors and images in the documentation we ship.

Only local targets are checked. External URLs are deliberately ignored: they
need the network and would make the check flaky. Run this after
scripts/comparison/generate.py and before opening a pull request.
"""

from __future__ import annotations

import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
FILES = [
    ROOT / "README.md",
    ROOT / "docs" / "COMPARISON.md",
    ROOT / "docs" / "comparison" / "README.md",
    ROOT / "docs" / "comparison" / "sources.md",
    ROOT / "docs" / "community" / "README.md",
    ROOT / "docs" / "community" / "REDDIT-ANNOUNCEMENT.md",
    ROOT / "docs" / "community" / "REDDIT-SHORT-ANNOUNCEMENT.md",
    ROOT / "docs" / "community" / "REDDIT-COMPARISON-POST.md",
    ROOT / "docs" / "community" / "REDDIT-REPLIES.md",
    ROOT / "docs" / "community" / "REDDIT-PUBLISHING-GUIDE.md",
]
LINK_RE = re.compile(r"!?\[[^\]]*\]\(([^)\s]+)(?:\s+\"[^\"]*\")?\)")


def slug(text: str) -> str:
    text = re.sub(r"<[^>]+>", "", text)
    text = re.sub(r"[^\w\s-]", "", text.strip().lower())
    return re.sub(r"\s+", "-", text)


def anchors_of(path: Path) -> set[str]:
    found: set[str] = set()
    text = path.read_text(encoding="utf-8")
    for match in re.finditer(r"<a\s+(?:id|name)=\"([^\"]+)\"", text):
        found.add(match.group(1))
    for line in text.splitlines():
        if line.startswith("#"):
            found.add(slug(line.lstrip("#").strip()))
    return found


def main() -> None:
    errors: list[str] = []
    checked = 0
    for path in FILES:
        if not path.exists():
            errors.append(f"missing document: {path.relative_to(ROOT)}")
            continue
        text = path.read_text(encoding="utf-8")
        own_anchors = anchors_of(path)
        for raw in LINK_RE.findall(text):
            target = raw.strip()
            if target.startswith(("http://", "https://", "mailto:", "obtainium:")):
                continue
            checked += 1
            file_part, _, anchor = target.partition("#")
            if not file_part:
                if anchor and anchor not in own_anchors:
                    errors.append(f"{path.relative_to(ROOT)}: missing anchor #{anchor}")
                continue
            resolved = (path.parent / file_part).resolve()
            try:
                resolved.relative_to(ROOT)
            except ValueError:
                errors.append(f"{path.relative_to(ROOT)}: link escapes the repository: {target}")
                continue
            if not resolved.exists():
                errors.append(f"{path.relative_to(ROOT)}: broken link {target}")
                continue
            if anchor and resolved.suffix == ".md":
                if anchor not in anchors_of(resolved):
                    errors.append(f"{path.relative_to(ROOT)}: missing anchor {target}")

    for svg in sorted((ROOT / "docs" / "branding").rglob("*.svg")):
        try:
            ET.parse(svg)
        except ET.ParseError as exc:
            errors.append(f"{svg.relative_to(ROOT)}: invalid SVG ({exc})")

    if errors:
        print("Documentation check failed:", file=sys.stderr)
        for error in errors:
            print(f"  - {error}", file=sys.stderr)
        sys.exit(1)
    print(f"OK: {len(FILES)} documents, {checked} relative links, all SVGs parse.")


if __name__ == "__main__":
    main()
