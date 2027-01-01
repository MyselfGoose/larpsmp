# LarpSMP Owner's Handbook

A handbook for the people who run a LarpSMP competition. It explains how to prepare, run and finish the competition from the website and in Minecraft, in plain English for owners with no technical background. It also marks clearly which jobs need the developer.

## PDF

[`dist/LarpSMP-Owners-Handbook.pdf`](dist/LarpSMP-Owners-Handbook.pdf): 99 A4 pages, with a clickable contents page and bookmarks. This is the file to hand out.

## Regenerate

This uses the same WeasyPrint setup as the [testing handbook](../user-guide/README.md):

```bash
python3 -m venv .venv
source .venv/bin/activate
pip install -r ../user-guide/requirements.txt
python source/build.py          # or: python source/build.py --html  (assemble only)
```

- `source/chapters/NN-*.html`: chapter text, assembled in file-name order. Each h1 and h2 goes into the contents page, and h3 task titles become link targets.
- `source/handbook.css`: the print design.
- `source/assets/screens/`: screenshots from the local dev stack with fixture data and private details hidden. `marks.json` holds the numbered callout boxes.
- `source/assets/art`, `source/assets/fonts`: the opener art and the site's brand fonts (SIL OFL).

Written and checked against the code on 2 January 2027 (commit `82c58a9`). If a button name, message or default changes, update the chapter that quotes it. In-game screens (sidebar, boss bars, dialogs) are drawn illustrations and are labelled as such.
