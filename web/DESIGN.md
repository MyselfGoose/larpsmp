# DESIGN.md — LarpSMP public site

**World: OVERPRINT.** The site is a *limited-ink screenprint broadside of the money war* — the
live standings as a printed artifact, not a glowing dashboard. It replaces the previous dark-SaaS /
esports scoreboard look (blue-black surfaces, neon-blue radial glows, gradient-text hero, eyebrow
kickers, identical card grids). Energy comes from **ink, halftone grain and overprint — never from
light or glow.** Mode: Operate / Read (people scan live data), so ambition shows as precision and a
committed world, not spectacle.

Implemented in `src/app/globals.css` (tokens + components, class-driven so every page inherits) and
`src/app/layout.tsx` (fonts + masthead). All data, queries, team identity and functionality are
unchanged.

## Color — full palette on warm dark stock

Physical scene: checked on phones across a 5-day event and on a shared screen at the live finale,
often indoors/evening → a warm dark stock, not a light one, and not blue-black.

| Role | Token | Value |
|------|-------|-------|
| Stock (ground) | `--ink` | `#15110d` |
| Plate / raised | `--ink-2` / `--ink-3` | `#1c1710` / `#251f16` |
| Hairline ruling | `--rule` / `--rule-2` | `#3a3326` / `#594f3b` |
| Text | `--paper` | `#f4eee2` |
| Muted / faint | `--muted` / `--faint` | `#bdb199` / `#8d8168` |
| **Money foil (brass)** | `--brass` / `--brass-bright` / `--brass-deep` | `#d7a94a` / `#f2d48a` / `#a97e2e` |
| Spot inks (teams) | `--ink-blue` / `--ink-red` / `--ink-yellow` | `#4b68e0` / `#e2513c` / `#ecba3d` |
| Live signal | `--live` | `#94c25a` |

**Rule:** brass is reserved for money and the leader — nothing else. Team colors are product truth
and come from the database per team (the spot-ink tokens are the print-tuned house equivalents).
Back-compat aliases (`--gold`, `--accent`, `--surface*`, `--text*`, `--team-*`, `--medal-*`) map onto
these so existing page markup inherits the world. Contrast: body/brass/muted all clear WCAG AA on
`--ink`; team color appears only on non-text dots (names stay `--paper`).

## Type — poster display + ledger mono

Self-hosted via `next/font/google` (variable):

- **Display** — `Bricolage Grotesque` (`--font-display`): headings, masthead, page titles, big numbers.
- **UI/body** — `Hanken Grotesk` (`--font-sans`): default body voice.
- **Ledger** — `Spline Sans Mono` (`--font-mono`), tabular: all money, ranks, stats, countdowns,
  table numerics, and small-caps labels. Mono is used for *measurement*, not as a costume.

Display tracking floor ≈ −0.03em; headings `line-height` 1.08. Labels are uppercase mono at
0.12–0.18em tracking.

## Signatures & motion

- **Off-register print registration** on the home headline: two faint ink ghosts (red `+2,1`, blue
  `−2,−1`, `mix-blend: screen`) that slide into register once on load. The one authored moment.
- **Printed ranking** is the hero — rank in a brass/mono stamp, team in display, wealth in brass
  mono; the leader row is printed larger with a brass wash (full treatment, never a one-sided bar).
- **Halftone grain**: a dot field (`--halftone`) on plates + a static fractal-noise paper overlay
  (`body::after`, blended, ~5% — no animation).
- Theming reaches browser surfaces: brass text selection, warm scrollbars, brass focus ring.
- **Reduced motion**: a global rule disables all animation/transition; the registration ghost lands
  statically in place.

## Component language

Printed plates with hairline ruling and a brass top-rule instead of glowing rounded cards; low radius
(3–4px); flat offset shadows only (no colored halos). Nav = uppercase tabs with a brass underline on
the current page. Buttons = brass "foil" with a hard `--brass-deep` drop. The home "rules of the war"
is a ruled ledger-note set and the directory is a printed index — neither is an icon-card grid.

## Craft-floor conformance (deliberate)

Removed: eyebrow/kicker above headings (ban), gradient text (ban), zero-offset neon halos, identical
icon-card grids as page structure, system display face. The small-caps label class is kept only for
**functional** data labels (table headers, stat labels), never as a decorative kicker.

## Known, out-of-scope

- The dev DB holds junk seed teams (many `$0` rows); the real event has three teams. Data, not design.
- The home win board lists all teams (existing query behavior), fine at the real roster size.
