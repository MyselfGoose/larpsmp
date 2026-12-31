---
name: larpsmp-design
description: LarpSMP web design system (MINT + Back Office). Use for any change to web/ pages, components or CSS: tokens, component language, banned patterns, per-area density, and the mandatory screenshot critique loop. Takes precedence over generic design skills for this project.
---

# LarpSMP design (MINT)

Source of truth: `web/DESIGN.md` (visual decisions) and `web/PRODUCT.md` (product truth). Read both before editing UI.

## Per-area density
- **Public** (`/`, standings, teams, players, events, activity): editorial. One dominant element per viewport (wealth plates on home, the ledger on activity). Series marks and foil allowed.
- **Portal** (`/me`): calm, personal. Balance plate + ledger + team. No rosettes larger than 64 px.
- **Ops** (`/ops`, `.backoffice`): console density, no ornament, no rosettes. Every action through `<CommandForm>`/`runCommand`; show command state with `<CommandStatus>`.

## Always
- Use tokens from `globals.css` (`--ground`, `--foil`, `--ink-*`, …); never hard-code new colours.
- Team colour via `teamInk(name)`; never trust a DB string as CSS.
- Money via `formatMoney`, tabular numerals; foil only for money values and the leader.
- Empty states say what will appear and when; errors say what failed and what to do.
- Admin pages call `requireCapability("admin_elevated")` (operator pages `operator` + elevated).

## Never
Eyebrows/kickers, section numbers, gradient text, side-bar accent borders, hard offset shadows, emoji/Unicode glyph icons, modals for simple tasks, fake live data, coordinates or hidden balances on public pages.

## Mandatory loop (every UI change)
1. `cd web && npm run typecheck && npm run lint && npm test`.
2. `node scripts/shots.mjs design/screenshots/after http://localhost:3000 <paths> 390,768,1280,1440 [storageState]`.
3. Open the screenshots; critique against DESIGN.md rules (hierarchy, contrast, overflow at 390, focus, empty/error states).
4. Fix and repeat until no high-severity finding remains. Keyboard pass + console check on changed pages.
