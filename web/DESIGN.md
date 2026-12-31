# DESIGN — MINT (with Back Office)

Replaces OVERPRINT (previous version: `git show e4f506e:web/DESIGN.md`). Chosen 2026-12-31 after rendering four directions on the same live data (`/lab/{mint,wire,dossier,exchange}`, dev only; screenshots in `design/screenshots/lab/`).

| Direction | Verdict |
|---|---|
| **MINT** (chosen) | Only direction where team identity is real (procedural series marks) and money is the hero. Reads well at 390 px; strips cleanly to Back Office for ops. |
| MATCHDAY WIRE | Very legible, but generic esports and tiring on history pages. Kept: one flat high-contrast **live strip**. |
| FIELD DOSSIER | Military framing ("theatre", "forces") is the cliché to avoid; weak for money. Dropped. |
| EXCHANGE (own) | Strong money metaphor; drifted to trading-app tropes and glyph arrows; split-flaps tire in tables. Kept: the **final cutoff as "the bank closes"**. |

## World
LarpSMP is the issuing bank of a five-day money war. Security printing, not fintech: an intaglio-dark ground, foil for money, each team a *series* with its own guilloche rosette in its ink. Ornament is allowed only where it carries identity (series marks) or value (wealth plates). Everything else is ruled sections and well-set numbers.

## Tokens (`src/app/globals.css :root`)
- Ground `--ground #101311`, raised `--raised #161A17`, sunken `--sunken #0C0E0D`, rule `--rule #2C332E`, rule-soft `--rule-soft #1E2420`.
- Text `--text #ECEDE6`, muted `--muted #A7ADA3` (≥ 7:1 / ≥ 4.6:1 on ground).
- **Foil** `--foil #C9A04A`: money values and the leader only. Never for decoration or links.
- Team inks (text-safe on ground): red `#EA5A42`, blue `#7D93FF`, yellow `#E9B53A`, green `#7DD58A`, aqua `#4FD1D9`, gold `#E3B341`, light_purple `#C08BFF`, white `#ECEDE6`, gray `#A7ADA3`. Teams store colour **names**; map with `teamInk()`.
- Status: live/ok `#7DD58A`, warn `#E9B53A`, danger `#F07A66`. Colour is never the only signal: chips carry words.
- Back Office (`/ops`): ground `#141617`, raised `#1B1E20`, same text/foil/status. No rosettes, no textures.
- Spacing base 4 px; steps 4/8/12/16/24/32/48/64. Radius 2 px (plates, chips) — printed matter, not pills.

## Type (self-hosted via `next/font/google`)
- **Display/denomination:** Big Shoulders (600/800), uppercase for legends and team names; numerals for wealth plates. Never in buttons, labels or table cells.
- **UI:** Hanken Grotesk 400/500/600/700, everything else.
- **Data:** Spline Sans Mono for times, ledger amounts, IDs. Not as a "technical" costume for labels.
- Tabular numerals everywhere money appears. Scale (rem): 0.8125 / 0.875 / 1 / 1.125 / 1.375 / 1.75 / 2.5; plates use `clamp(3rem, 7vw, 6rem)`.

## Components
- **Live strip** (`.strip`): flat light bar with status word, event, phase, clock. Present only when something is live or the server is offline/frozen; absent otherwise.
- **Wealth plates** (`.plates`): leader plate wider with large series mark, foil denomination, share bar; others smaller. Mobile: leader plate then compact rows.
- **Series mark** (`<SeriesMark>`): deterministic rosette from the team slug; sizes 20 / 64 / 220.
- **Ledger** (`.ledger`): ruled rows (time · description · amount). Tables become ranked rows on mobile, except the ops ledger (horizontal scroll, sticky first column).
- **Section** (`.section` + `.section__title`): the default container is a ruled section, not a card. Cards only for separate objects (lots, bouts, sessions).
- **Status chip** (`.chip--ok|wait|warn|error`): Queued → Running → Done / Rejected (reason) / Expired / Unknown outcome.
- **Command form** (`<CommandForm>`): manifest-driven fields, reason, preview where meaningful, inline confirm for destructive actions, step-up note.
- **Console** (`/ops` layout): left rail on desktop, top tabs on mobile, server status in the header.

## Rules
1. Money is the hero; set it large, tabular, foil only for money and the leader.
2. Live state is unmistakable when present and absent when not. Never fake it.
3. Every empty state says what will appear and when.
4. No eyebrows/kickers above headings, no section numbers, no hard offset shadows, no side-bar accent borders, no gradient text, no emoji or Unicode glyphs as icons (inline SVG, 1.5 px stroke).
5. Focus: 2 px foil outline, offset 2 px. Touch targets ≥ 44 px. `prefers-reduced-motion` disables all motion. `forced-colors` respected.
6. Motion: 150–200 ms state transitions only; the series mark may draw in once on a team page.
7. Times in the competition zone with the zone named once per page.

## Verification loop
Screenshot 390 / 768 / 1280 / 1440 (`node scripts/shots.mjs`), critique against these rules, fix, repeat. Keyboard pass and console check on every changed page.
