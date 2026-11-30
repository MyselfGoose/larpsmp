#!/usr/bin/env python3
"""Assemble the LarpSMP in-game guide and render a PDF with WeasyPrint."""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "source"
CHAPTERS = SOURCE / "chapters"
DIST = ROOT / "dist"
ASSEMBLED = SOURCE / "handbook.html"
PDF_NAME = "LarpSMP-Testing-Handbook.pdf"

CHAPTER_ORDER = [
    "00-cover.html",
    "01-howto.html",
    "02-world.html",
    "03-join.html",
    "04-money.html",
    "05-combat.html",
    "06-player-commands.html",
    "07-host.html",
    "08-roster.html",
    "09-capture.html",
    "10-auctions.html",
    "11-ace.html",
    "12-glad.html",
    "13-help.html",
]

HTML_SHELL = """<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8"/>
  <title>LarpSMP Guide</title>
  <meta name="author" content="LarpSMP"/>
  <meta name="description" content="In-game guide for playing and hosting LarpSMP."/>
  <link rel="stylesheet" href="design.css"/>
</head>
<body>
{body}
</body>
</html>
"""


def assemble() -> Path:
    missing = [name for name in CHAPTER_ORDER if not (CHAPTERS / name).is_file()]
    if missing:
        raise SystemExit(f"Missing chapter files: {', '.join(missing)}")

    parts = [f"<!-- {name} -->\n{(CHAPTERS / name).read_text(encoding='utf-8').strip()}\n" for name in CHAPTER_ORDER]
    html = HTML_SHELL.format(body="\n".join(parts))
    ASSEMBLED.write_text(html, encoding="utf-8")
    print(f"Assembled {ASSEMBLED} ({len(html):,} bytes, {len(CHAPTER_ORDER)} chapters)")
    return ASSEMBLED


def render_pdf(html_path: Path, pdf_path: Path) -> None:
    from weasyprint import HTML

    DIST.mkdir(parents=True, exist_ok=True)
    print(f"Rendering PDF → {pdf_path}")
    HTML(filename=str(html_path), base_url=str(SOURCE)).write_pdf(str(pdf_path))
    print(f"Wrote {pdf_path} ({pdf_path.stat().st_size:,} bytes)")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--assemble-only", action="store_true")
    parser.add_argument("--pdf", type=Path, default=DIST / PDF_NAME)
    args = parser.parse_args()
    html_path = assemble()
    if not args.assemble_only:
        render_pdf(html_path, args.pdf)
    return 0


if __name__ == "__main__":
    sys.exit(main())
