# Testing

## Automated

```bash
./gradlew build
```

JUnit 5 tests under `src/test/java/com/larpsmp/moneyevent/`. Many integration tests need Postgres (`LARPSMP_JDBC_URL`).

### Coverage areas

| Area | Examples |
|------|----------|
| Auth | Signup/login/verify, rate limit, password/code hashers, integration flows |
| Money | Starting balance, transfer/add/remove/set, concurrency, team wealth, formats, command controller |
| Teams | CRUD, captains, tiers, colors, soft warnings |
| Player state | Repository round-trip, codec, session manager |
| Config / email | EnvSettings, templates |
| Combat | Attack memory window, block ownership, kill attribution → death settlement |
| Capture | Advantage math, progress engine, session payout/idempotency/restart, temp-block rows, config load |
| Auction | Session/reps lock, bid rejects, `/auction pay` settlement idempotency, previous-bidder forfeit, runtime restore |
| Ace Hunt | Placement scoring (2/1/0, worse-place ties), prep non-scoring, hunt kill once, restart resume, phase timers, stop clears session |
| Gladiators | Double round-robin shape, kit-ban turns, 3v3/1v1 scoring, skip quota, payout idempotency ($0 place), kill money off/on, restart mid-session |
| Roles / authz | Competitor/spectator mutual exclusion, standings/wealth filters, death skip for non-competitors, plugin admin vs server operator |

### Gaps

No automated tests yet for Bukkit sidebar UI, live in-world Paper damage/occupancy/barrier meshes, boss-bar pixels, or Resend HTTP client live calls.

## Manual / local Paper

Quick smoke after `./scripts/dev-server.sh`:

1. Sign up + email verify (wallet starts at $0)
2. Reconnect + log in (balance preserved; no second wallet row)
3. Assign to a team → `$200` competitor starting balance once
4. `/pay` online and offline
5. `/larp money give|take|set`
6. `/larp teams` dialog: assign team, captain, tier
7. Sidebar Team Money updates when roster or balances change
8. Restart Paper; confirm wallets, teams, tiers, bodies persist

## Website end-to-end tests (Playwright, 2026-12-31)

Runs against the **local dev stack only** (the config refuses any non-localhost URL):

1. Postgres (Docker, 5433) with the dev fixtures (`scripts/seed-dev-fixtures.sql`): fixture players use
   `@fixture.invalid` emails and share one dev-only password. Never give a real account that password.
2. Paper with the plugin and the dev mail sink: `LARPSMP_EMAIL_MODE=sink` (admin codes are written to
   `dev-server/plugins/MoneyEvent/mail-sink/` instead of being emailed).
3. `cd web && npm run dev`, then:

```bash
cd web && LARP_FIXTURE_PASSWORD='<dev fixture password>' npm run e2e
```

Global setup signs in `rex` (captain), `tom` (member) and `ana` (admin). `ana` gets two saved states: `admin`
(a plain login, which is all an admin needs) and `verified` (the optional step-up: the real email-code flow at
`/ops/verify`, including one deliberately wrong code, for the sensitive actions marked `stepUp`). Codes are
capped at 6 per account per hour, so a still-valid verified state in `web/e2e/.auth/` is reused;
`E2E_FRESH_MFA=1` forces a new code. `admins.spec.ts` also drives the console (`/larp op`, `/larp deop`) through
a fifo when `E2E_CONSOLE_FIFO` points at the dev server's console pipe; without it that test skips. Some
tests send real (state-preserving) commands, so never run the suite against real competition data.

Helpers: `node scripts/shots.mjs <outDir> <baseUrl> <paths> [widths] [storageState]` (screenshots) and
`node scripts/page-audit.mjs <baseUrl> <paths> [widths] [storageState]` (overflow, console errors, axe).
