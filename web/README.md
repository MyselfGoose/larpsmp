# LarpSMP — public standings site (WEB-F)

A Next.js (App Router, strict TypeScript) website that shows the LarpSMP money competition:
team wealth (the win board), player balances, and kill leaders, plus team and player pages.

It reads **only** the `public_*` views created by migration `V019` (WEB-E), through the
read-only `larpsmp_public_reader` role. No plugin JAR, no base-table access, no auth UI.

## Requirements

- Node 20+ (developed on Node 26)
- A reachable PostgreSQL with the WEB-E views and the reader role (see the plugin repo's
  `scripts/create-public-reader.sh`)

## Setup

```bash
cd web
npm install
cp .env.example .env.local   # then edit DATABASE_URL to point at the reader role
```

Create the reader role once (from the repo root):

```bash
LARPSMP_PUBLIC_READER_PASSWORD='choose-a-password' ./scripts/create-public-reader.sh
```

Set `DATABASE_URL` in `web/.env.local`, e.g.:

```
DATABASE_URL=postgresql://larpsmp_public_reader:choose-a-password@127.0.0.1:5433/larpsmp
```

## Develop

```bash
npm run dev          # http://localhost:3000
npm run typecheck    # tsc --noEmit (strict)
npm test             # unit tests for formatters (node --test)
npm run lint         # eslint
```

## Build & run (production)

```bash
npm run build
npm start            # runs: next start -H 0.0.0.0  (reads PORT from the environment)
```

`npm start` binds `0.0.0.0` and honors `PORT`, so a single container/VM web service just needs
`DATABASE_URL` and `PORT` set. The filesystem is treated as ephemeral; nothing is written at
runtime.

## Routes

| Route | Purpose |
|-------|---------|
| `/` | Hero + team wealth win board + "how winning works" |
| `/leaderboards/teams` | Full team wealth standings |
| `/leaderboards/players` | Player balances |
| `/leaderboards/kills` | Kill leaders (excludes event kills + friendly fire) |
| `/teams` | Team cards |
| `/teams/[key]` | Team roster (slug or id) |
| `/players` | Player index |
| `/players/[username]` | Balance, team, tier, kills, recent activity teaser |
| `/events` | Stub until WEB-G |
| `/api/standings/{teams,players,kills}` | JSON for the ~5s client poll |
| `/healthz` | `200 {"status":"ok"}` when the reader responds, else `503` |

## Data & refresh

- Server components render current standings per request (`dynamic = "force-dynamic"`).
- Leaderboards poll their JSON endpoint about every 5s **while the tab is visible**
  (Page Visibility API). On a failed poll the last good snapshot is kept and a subtle
  "reconnecting" notice shows.
- Every DB row is validated with zod at the boundary (`src/lib/schema.ts`); a schema drift
  surfaces as a logged boundary error, never a wrong number or a leaked stack trace.

## Security

- Reader credentials only; the role can SELECT the `public_*` views and nothing else.
- Parameterized queries throughout; no string interpolation into SQL.
- Baseline security headers (CSP, `X-Content-Type-Options`, `X-Frame-Options`,
  `Referrer-Policy`) in `next.config.ts`.
- SQL/connection errors are logged server-side and returned to clients as a generic message.

## Design

Dark broadcast / esports-scoreboard aesthetic. Team accents Blue `#5555FF`, Red `#FF5555`,
Yellow `#FFFF55`; money in gold. Tables on desktop, stacked cards on narrow viewports;
numeric ranks are always shown (never color-only). Targets WCAG AA contrast.
