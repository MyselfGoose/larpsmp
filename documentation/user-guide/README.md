# LarpSMP Testing Handbook

Professionally designed user manual and testing-team companion for the **MoneyEvent** Paper plugin (LarpSMP).

## Deliverables

| Path | Description |
|------|-------------|
| [`dist/LarpSMP-Testing-Handbook.pdf`](dist/LarpSMP-Testing-Handbook.pdf) | Final PDF for distribution |
| [`source/`](source/) | Editable HTML/CSS source, diagrams, figures |
| [`source/chapters/`](source/chapters/) | Chapter fragments |
| [`coverage/inventory.md`](coverage/inventory.md) | Coverage tracker |
| [`build/build.py`](build/build.py) | Assemble + WeasyPrint render |

## Regenerate the PDF

From this directory:

```bash
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
python build/build.py
```

Requirements: Python 3.11+, WeasyPrint system libraries (Pango/Cairo — typically already present on desktop Linux). Fonts used: DejaVu Sans/Serif, JetBrains Mono.

Assemble HTML only:

```bash
python build/build.py --assemble-only
```

## Design notes

- Visual identity follows in-game accents (gold commands, aqua titles, team blue/red/yellow).
- Interface figures are labeled reconstructions from plugin dialog strings when live Minecraft screenshots are unavailable.
- Handbook content is verified against plugin source; where `documentation/` and code disagree, the handbook follows the code.

## Scope

Plugin **MoneyEvent 0.1.0** · Minecraft / Paper **1.21.11** · Handbook version **1.0** (30 November 2026).
