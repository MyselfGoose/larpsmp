#!/usr/bin/env python3
"""Assemble LarpSMP Testing Handbook HTML and render PDF with WeasyPrint."""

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
    "01-how-to-use.html",
    "02-toc.html",
    "03-overview.html",
    "04-people.html",
    "05-setup.html",
    "06-auth.html",
    "07-money-teams.html",
    "08-combat-spawn.html",
    "09-capture.html",
    "10-auctions.html",
    "11-acehunt.html",
    "12-gladiators.html",
    "13-privileges.html",
    "14-roster.html",
    "15-admin-money.html",
    "16-world-prep.html",
    "17-host-events.html",
    "18-command-school.html",
    "19-player-commands.html",
    "20-larp-commands.html",
    "21-testing.html",
    "22-troubleshooting.html",
    "23-faq.html",
    "24-glossary.html",
    "25-quickref.html",
    "26-appendix.html",
]

HTML_SHELL = """<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8"/>
  <title>LarpSMP Testing Handbook — MoneyEvent 0.1.0</title>
  <meta name="author" content="LarpSMP"/>
  <meta name="description" content="User manual and testing team companion for the LarpSMP MoneyEvent Paper plugin."/>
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

    parts: list[str] = []
    for name in CHAPTER_ORDER:
        text = (CHAPTERS / name).read_text(encoding="utf-8")
        parts.append(f"<!-- {name} -->\n{text.strip()}\n")

    body = "\n".join(parts)
    html = HTML_SHELL.format(body=body)
    ASSEMBLED.write_text(html, encoding="utf-8")
    print(f"Assembled {ASSEMBLED} ({len(html):,} bytes, {len(CHAPTER_ORDER)} chapters)")
    return ASSEMBLED


def render_pdf(html_path: Path, pdf_path: Path) -> None:
    from weasyprint import HTML

    DIST.mkdir(parents=True, exist_ok=True)
    print(f"Rendering PDF → {pdf_path}")
    HTML(filename=str(html_path), base_url=str(SOURCE)).write_pdf(str(pdf_path))
    size = pdf_path.stat().st_size
    print(f"Wrote {pdf_path} ({size:,} bytes)")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--assemble-only", action="store_true")
    parser.add_argument(
        "--pdf",
        type=Path,
        default=DIST / PDF_NAME,
        help="Output PDF path",
    )
    args = parser.parse_args()

    html_path = assemble()
    if args.assemble_only:
        return 0

    render_pdf(html_path, args.pdf)
    return 0


if __name__ == "__main__":
    sys.exit(main())
