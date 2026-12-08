#!/usr/bin/env python3
"""Build the Reddit publishing kit from the generated assets.

Output: dist/TV-Tools-Reddit-Publishing-Kit.zip
The archive is git-ignored; it is a delivery artefact, not a source file.

    python scripts/comparison/build_publishing_kit.py
"""

from __future__ import annotations

import shutil
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DIST = ROOT / "dist"
KIT = DIST / "TV-Tools-Reddit-Publishing-Kit"
ZIP = DIST / "TV-Tools-Reddit-Publishing-Kit.zip"

DOCS = [
    ("REDDIT-ANNOUNCEMENT.md", "01-announcement.md"),
    ("REDDIT-SHORT-ANNOUNCEMENT.md", "02-short-announcement.md"),
    ("REDDIT-COMPARISON-POST.md", "03-comparison-post.md"),
    ("REDDIT-REPLIES.md", "04-replies.md"),
    ("REDDIT-PUBLISHING-GUIDE.md", "05-publishing-guide.md"),
]

IMAGES = [
    ("docs/branding/reddit-release-announcement.png", "images/01-release-announcement.png"),
    ("docs/branding/reddit-comparison.png", "images/02-comparison.png"),
    ("docs/branding/reddit-carousel/01-intro.png", "images/carousel/01-intro.png"),
    ("docs/branding/reddit-carousel/02-remote.png", "images/carousel/02-remote.png"),
    ("docs/branding/reddit-carousel/03-install-files.png", "images/carousel/03-install-files.png"),
    ("docs/branding/reddit-carousel/04-apps-debloat.png", "images/carousel/04-apps-debloat.png"),
    ("docs/branding/reddit-carousel/05-themes.png", "images/carousel/05-themes.png"),
    ("docs/branding/reddit-carousel/06-links.png", "images/carousel/06-links.png"),
    ("docs/branding/comparison.png", "images/03-comparison-wide.png"),
    ("docs/branding/comparison-detailed.png", "images/04-comparison-detailed.png"),
]

KIT_README = """# TV Tools — Reddit publishing kit (2.2.6)

Nothing in this kit has been posted. Read `05-publishing-guide.md` and the
subreddit's current rules before you publish anything.

## What to post

| Post | File | Images |
| --- | --- | --- |
| Release announcement | `01-announcement.md` | `images/01-release-announcement.png`, then carousel 01, 02, 04 |
| Megathread comment | `02-short-announcement.md` | none |
| Comparison post | `03-comparison-post.md` | `images/02-comparison.png` (or the wide `03-comparison-wide.png` for a link) |

`04-replies.md` is for the comment section. Keep the disclosure line in the first
paragraph of every post.

## Before posting

1. Re-read the subreddit rules and the pinned self-promotion megathread.
2. Confirm https://github.com/Avithegod2010/TV-Tools/releases/tag/v2.2.6 resolves.
3. Confirm the comparison page is live on `main` before linking it.
4. Add alt text to every image: describe the screen, not the app name.
5. Do not post in more than one venue on the same day.

## Image notes

- All images are 1080×1350 except `03-comparison-wide.png` (1600×1055) and
  `04-comparison-detailed.png` (1600×3678).
- Upload PNG, not SVG.
- The carousel screenshots are the real app screenshots already published in the
  repository README. They include a private LAN address and the TV's name; if
  that matters to you, recapture them before posting.

## Source

Everything was generated from `docs/comparison/data.json` in the TV Tools
repository. Regenerate with `python scripts/comparison/generate.py`.
"""


def main() -> None:
    if KIT.exists():
        shutil.rmtree(KIT)
    (KIT / "images" / "carousel").mkdir(parents=True)

    (KIT / "README.md").write_text(KIT_README, encoding="utf-8")
    for source, target in DOCS:
        shutil.copyfile(ROOT / "docs" / "community" / source, KIT / target)
    for source, target in IMAGES:
        destination = KIT / target
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ROOT / source, destination)
    shutil.copyfile(ROOT / "docs" / "COMPARISON.md", KIT / "06-full-comparison.md")

    ZIP.parent.mkdir(parents=True, exist_ok=True)
    if ZIP.exists():
        ZIP.unlink()
    with zipfile.ZipFile(ZIP, "w", zipfile.ZIP_DEFLATED) as archive:
        for path in sorted(KIT.rglob("*")):
            if path.is_file():
                archive.write(path, Path("TV-Tools-Reddit-Publishing-Kit") / path.relative_to(KIT))

    size = ZIP.stat().st_size / 1024
    print(f"Built {ZIP.relative_to(ROOT)} ({size:.0f} KB)")


if __name__ == "__main__":
    main()
