#!/usr/bin/env python3
"""Build the LarpSMP Owner's Handbook.

  python build.py            assemble handbook.html and render ../dist/LarpSMP-Owners-Handbook.pdf
  python build.py --html     assemble only (open handbook.html in a browser to proof)

Source pieces:
  chapters/NN-*.html   chapter bodies, in file-name order
  handbook.css         the print design
  assets/screens/      screenshots (2x) and marks.json (numbered callout boxes, as fractions of each image)

Figure shortcut inside a chapter:
  <figure class="shot w-75" data-shot="money-give-filled" data-marks="1,2,3">
    <figcaption>…</figcaption>
  </figure>
data-marks picks recorded boxes (1-based, in recorded order) and numbers them 1, 2, 3… in the order given.
"""
from __future__ import annotations

import argparse
import html
import json
import re
from pathlib import Path

SRC = Path(__file__).resolve().parent
ROOT = SRC.parent
CHAPTERS = SRC / "chapters"
SCREENS = SRC / "assets" / "screens"
OUT_HTML = SRC / "handbook.html"
OUT_PDF = ROOT / "dist" / "LarpSMP-Owners-Handbook.pdf"

MARKS = json.loads((SCREENS / "marks.json").read_text())


def slug(text: str) -> str:
    s = re.sub(r"<[^>]+>", "", text)
    s = html.unescape(s).lower()
    s = re.sub(r"[^a-z0-9]+", "-", s).strip("-")
    return s[:60] or "section"


def render_shot(match: re.Match) -> str:
    attrs, inner = match.group(1), match.group(2)
    name = re.search(r'data-shot="([^"]+)"', attrs).group(1)
    if not (SCREENS / f"{name}.png").is_file():
        raise SystemExit(f"Missing screenshot: {name}")
    picks = re.search(r'data-marks="([^"]*)"', attrs)
    recorded = MARKS.get(name, {}).get("marks", [])
    frame = [f'<img src="assets/screens/{name}.png" alt=""/>']
    if picks and picks.group(1).strip():
        for label, idx in enumerate(picks.group(1).split(","), start=1):
            m = recorded[int(idx) - 1]
            x, y, w, h = (m[k] * 100 for k in ("x", "y", "w", "h"))
            frame.append(f'<div class="mark" style="left:{x:.2f}%;top:{y:.2f}%;width:{w:.2f}%;height:{h:.2f}%"></div>')
            frame.append(f'<div class="pin" style="left:{x:.2f}%;top:{y:.2f}%">{label}</div>')
    return f'<figure{attrs}><div class="frame">{"".join(frame)}</div>{inner}</figure>'


def assemble() -> str:
    files = sorted(CHAPTERS.glob("*.html"))
    body = "\n".join(f"<!-- {f.name} -->\n{f.read_text(encoding='utf-8')}" for f in files)

    body = re.sub(r'<figure((?:(?!>)[\s\S])*?class="shot[^"]*"[^>]*)>([\s\S]*?)</figure>', render_shot, body)

    # Give every h1-h3 an id (h3 = task titles, for cross-references); h1/h2 make the contents.
    toc: list[dict] = []
    used: set[str] = set()

    def uniq(s: str) -> str:
        base, n = s, 2
        while s in used:
            s = f"{base}-{n}"; n += 1
        used.add(s)
        return s

    def heading(m: re.Match) -> str:
        level, attrs, text = m.group(1), m.group(2), m.group(3)
        if 'id="' in attrs:
            hid = re.search(r'id="([^"]+)"', attrs).group(1); used.add(hid)
        else:
            hid = uniq(slug(text)); attrs += f' id="{hid}"'
        if "data-notoc" not in attrs and level in "12":
            entry = {"id": hid, "text": re.sub(r"<[^>]+>", "", text).strip()}
            if level == "1":
                num = re.search(r'data-num="([^"]+)"', attrs)
                entry["num"] = num.group(1) if num else ""
                entry["subs"] = []
                toc.append(entry)
            elif toc:
                toc[-1]["subs"].append(entry)
        return f"<h{level}{attrs}>{text}</h{level}>"

    body = re.sub(r"<h([123])([^>]*)>([\s\S]*?)</h\1>", heading, body)

    items = []
    for ch in toc:
        subs = "".join(f'<li class="toc__sub"><a href="#{s["id"]}"><span>{s["text"]}</span></a></li>' for s in ch["subs"])
        items.append(
            f'<li><div class="toc__ch"><span class="num">{ch["num"]}</span><a href="#{ch["id"]}">{ch["text"]}</a></div>'
            + (f'<ul class="toc__subs">{subs}</ul>' if subs else "") + "</li>")
    body = body.replace("<!--TOC-->", f'<ol class="toc">{"".join(items)}</ol>')

    doc = f"""<!DOCTYPE html>
<html lang="en-GB"><head><meta charset="utf-8"/>
<title>LarpSMP Owner’s Handbook</title>
<meta name="author" content="LarpSMP"/>
<meta name="description" content="How to prepare, run and finish a LarpSMP competition."/>
<link rel="stylesheet" href="handbook.css"/></head>
<body>
{body}
</body></html>"""
    OUT_HTML.write_text(doc, encoding="utf-8")
    print(f"assembled {OUT_HTML.name}: {len(files)} chapters, {len(toc)} TOC chapters")
    return doc


def render() -> None:
    from weasyprint import HTML
    HTML(filename=str(OUT_HTML), base_url=str(SRC)).write_pdf(str(OUT_PDF), pdf_variant=None)
    print(f"wrote {OUT_PDF} ({OUT_PDF.stat().st_size:,} bytes)")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--html", action="store_true")
    a = ap.parse_args()
    assemble()
    if not a.html:
        render()
