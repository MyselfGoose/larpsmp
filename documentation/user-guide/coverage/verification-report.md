# Handbook verification report

**Document:** `dist/LarpSMP-Testing-Handbook.pdf`  
**Version:** Handbook 1.0 · MoneyEvent 0.1.0 · Paper 1.21.11  
**Date:** 30 November 2026

## Build

| Check | Result |
|-------|--------|
| Assemble HTML | 27 chapter fragments → `source/handbook.html` |
| Render | WeasyPrint 70 → PDF |
| Page count | **127** |
| File size | ~1.5 MB |
| Metadata | Title + author embedded |
| PDF outline / bookmarks | Present (315 heading destinations) |
| TOC internal links | Present with target page numbers |
| Fonts | DejaVu Sans/Serif, JetBrains Mono |

## Visual inspection

Rendered sample pages with pypdfium2 and reviewed:

- Cover
- Document control
- How to use / callout legend
- Contents (with page numbers)
- Setup, auth, money, combat, events, host procedures
- Player and `/larp` command reference cards
- Testing, troubleshooting, FAQ, glossary
- Appendix (final pages)

### Fixes applied after first render

1. Orphaned appendix control box on a nearly empty last page → wrapped end matter in `keep-together`.
2. Large tables pushed glossary heading onto an empty page → allowed tables to break across pages.
3. TOC page numbers via CSS `target-counter`.

### Remaining limitations

| Item | Status |
|------|--------|
| Live Minecraft screenshots | **Not captured** — no Minecraft client automation in this environment. Interface figures are labeled reconstructions from plugin dialog/HUD strings. |
| Live in-game re-verification of every boss bar pixel / barrier mesh | Relies on code + automated tests; manual Paper play still required by testers |
| Resend live email delivery | Environment-dependent; handbook documents sandbox recipient limit |

## Content coverage

See [`inventory.md`](inventory.md). All inventoried features, commands, workflows, roles, edge cases, and testing procedures are **DOCUMENTED**. Command syntax and user-facing messages were checked against plugin controllers and `config.yml` while writing.

## Regeneration

```bash
cd documentation/user-guide
source .venv/bin/activate   # or recreate from requirements.txt
python build/build.py
```
