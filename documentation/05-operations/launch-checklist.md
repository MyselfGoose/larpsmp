# LarpSMP 2.0 — Operations & launch checklist

Practical, ordered steps to take LarpSMP from a green build to a live 5-day event. This is the
human/infra-dependent companion to the platform plan; it does **not** repeat the code-level feature
status.

> **Golden rules.** Never run a new migration against the real database without a fresh backup first.
> Never commit `.env`, `web/.env.local`, or any file holding DB/Resend credentials. Test destructive or
> migration changes against the local dev Postgres with disposable data, never production.

---

## 1. Prerequisites (one-time)

- **Java 21** — the Gradle toolchain auto-provisions it into `~/.gradle/jdks`; do not change
  `JAVA_HOME`. Build with `./gradlew build`.
- **PostgreSQL 16+** reachable from the server. Local dev uses Docker on `127.0.0.1:5433`
  (`./scripts/dev-server.sh`, which may need sudo — never run it unattended).
- **Resend** account + verified sending domain, API key in the plugin `.env` (email verification,
  password reset, the optional admin step-up code). Never send real email from a test run without authorization.
- **Node 20+** and a host for the Next.js site (`web/`).
- **Caddy** for HTTPS termination and reverse proxy.

## 2. Plugin configuration

1. Copy `.env.example` → `.env` and fill DB + Resend credentials (never commit it).
2. `dev-server/plugins/MoneyEvent/config.yml` is generated from `.env`; in production, review the real
   `config.yml` so every new key has a sane value.
3. All event-specific config (finale world, capture points, spawn points, etc.) must be set via in-game
   define commands before the event.
   `/larp finale start` refuses to run unless the competitor spawn, **all 3 capture points, all 5 egg spawns and the portal** are defined, so the finale map must be complete before Day 5.
4. `auth.auto-login-bound-uuid` must stay **false**. The server runs in offline mode, so the profile UUID is only a launcher name and anyone can present it; remember-me would then admit them as that player with no password. Even when enabled, admins and operators are never auto-admitted and sessions older than `auth.auto-login-max-days` (14) are ignored. The live server's current value must also be false.
5. The capture "twice per day" count follows `competition.timezone` (it used to follow UTC). Deploy before Day 1; if the jar goes out mid-competition with a non-UTC zone, that day's count can be split or reset.

## 3. Database

1. **Back up first**: `pg_dump` the production database before the first start and before every later
   migration.
2. Migrations are applied automatically on plugin enable, in order, tracked in `schema_migrations`
   (current head **V033**). They are append-only; never edit an applied `Vxxx__*.sql`.
   - Do **not** apply migration SQL by hand with `psql`.
3. Verify after enable: `SELECT version FROM schema_migrations ORDER BY version;` ends at the newest migration (V031 or later on this branch).
4. **A production database that is behind** (for example a Neon branch still at V015 with no `larpsmp_*` roles) must never be upgraded in place. Branch or back it up first, start the plugin once so it applies the missing migrations itself, then do section 4 below, then smoke-test: sign in on the site, open `/ops`, verify the admin email code, and run one harmless command.

## 4. Web roles (run after every migration)

Three database roles for the web app, created by the idempotent script:

```bash
LARPSMP_PUBLIC_READER_PASSWORD='...' \
LARPSMP_WEB_AUTH_PASSWORD='...' \
LARPSMP_WEB_APP_PASSWORD='...' \
./scripts/create-web-roles.sh
```

| Role | Purpose |
|---|---|
| `larpsmp_public_reader` | SELECT on `public_*` views only |
| `larpsmp_web_auth` | Login and session management (reads password hashes) |
| `larpsmp_web_app` | Authenticated reads + command insertion (no hash access) |

**Re-run it after any migration that adds or recreates a view or table the roles need.** V030 added
`public_live`, `public_schedule`, `public_wealth_history` and `public_results`; without the re-run the
public site shows "unavailable" for the live strip, schedule and chart.

Before trusting a changed role script, run `./scripts/verify-web-roles.sh`: it builds a scratch database from the migrations only, runs `create-web-roles.sh` against it with scratch role names and checks every statement the site needs (it failed on the original grants and passes now). It never touches your real database or roles.

Use **three different passwords** and keep the `web_auth` one out of anything but the web host: that
role can create sessions (it cannot set MFA columns, which only the plugin writes).

Make sure Postgres does **not** log statements or parameters for the web roles (`log_statement`,
`auto_explain.log_parameter_max_length`): web commands carry the session proof and, for the optional step-up, the
code as query parameters.

## 5. Website (`web/`)

1. Set `web/.env.local` (never commit; see `web/.env.example`):
   - `DATABASE_URL` — public reader role
   - `AUTH_DATABASE_URL` — web_auth role
   - `APP_DATABASE_URL` — web_app role
   - `SITE_ORIGIN` — the exact public origin (e.g. `https://larpsmp.example.com`, no trailing slash).
     **Required in production**: without it every Server Action (login, commands) is refused.
   - `TRUSTED_PROXY_HOPS` — how many proxies in front of Next append to `X-Forwarded-For`.
     `1` for Caddy alone (default). `2` if a CDN such as Cloudflare sits in front of Caddy. Wrong values
     either let attackers dodge login rate limits or make everyone share one limit.
   - `IP_HASH_SECRET` — any long random string; keys the stored hashes of client addresses (rate limits, sessions). Unset works but logs a warning and uses a fixed key.
2. Build and start:
   ```bash
   cd web && npm ci && npm run build && npm start
   ```
   `npm start` binds to `127.0.0.1:3000`. Caddy must be the only public listener: if Next were exposed
   directly, `X-Forwarded-For` would be client-controlled. (`npm run start:lan` binds `0.0.0.0` for LAN
   testing only.)

## 6. Caddy reverse proxy

Caddy provides automatic HTTPS. Example `Caddyfile`:

```
larpsmp.example.com {
    reverse_proxy localhost:3000
    header X-Forwarded-Proto https
}
```

Caddy (with no `trusted_proxies` configured) replaces any client-sent `X-Forwarded-For` with the real
peer address, so `TRUSTED_PROXY_HOPS=1` is correct for this setup.

## 7. systemd (recommended)

Create service units for:
- `larpsmp-web.service` — `npm start` in `web/`, restart on failure
- Paper server (if not already managed)

Startup order: PostgreSQL → Paper plugin (runs migrations) → `create-web-roles.sh` → web.

## 8. Pre-event verification

- `./gradlew build` green (plugin: 272 tests on 2027-01-01).
- `cd web && npm run typecheck && npm run lint && npm test && npm run build` green (web unit: 41 tests).
- End-to-end against the **local dev stack only** (Paper running with `LARPSMP_EMAIL_MODE=sink`, dev
  fixtures loaded): `cd web && LARP_FIXTURE_PASSWORD=<dev fixture password> npm run e2e` (132 tests:
  routes, roles, forged requests, a real step-up code via the mail sink, a real command round trip). It refuses
  any non-localhost URL; never point it at real competition data. Each fresh run uses one admin code
  for the fixture admin `ana` (cap: 6 per hour); a valid verified state is reused between runs.
- Production build check: `npm run build && npx next start -p 3100`, then
  `E2E_BASE_URL=http://127.0.0.1:3100 E2E_SKIP_AUTH=1 E2E_PROD=1 npx playwright test e2e/public.spec.ts`.
- The plugin limits each admin to 60 web commands per 10 minutes and the suite sends roughly 60 as `ana` (right at the limit): wait 10 minutes between full e2e runs or the restore step of `visibility.spec.ts` times out (it leaves the competition visible again once the limit clears).
- Rehearse a production build beside `next dev` with `NEXT_DIST_DIR=.next-prod npm run build`, then
  `NEXT_DIST_DIR=.next-prod SITE_ORIGIN=http://127.0.0.1:3100 npx next start -H 127.0.0.1 -p 3100` and
  run the whole suite with `E2E_BASE_URL=http://127.0.0.1:3100 E2E_PROD=1`. Afterwards `git checkout web/tsconfig.json` (Next edits it).
- Ledger integrity (read-only): `docker exec -i larpsmp-postgres psql -U larpsmp -d larpsmp -F' | ' -At -f - < scripts/ledger-integrity.sql`. Expect no negative wallets or tail mismatches; `chain_gap` rows dated before 2026-12-29 are historical dev data.
- Re-run `scripts/create-web-roles.sh` on any existing database after upgrading: the auth role now also needs UPDATE on `web_sessions.idle_expires_at`, otherwise sessions never slide.
- Boot the dev Paper server; exercise:
  - Signup → email verify → login → `/logout` → auto-admit on rejoin.
  - Web login at `/login`, player dashboard at `/me`.
  - Admin access: there is no elevation. Sign in as an admin and every ops page works. `/ops/verify` (email code, valid 30 min) is needed only for the actions marked as sensitive (money above the policy threshold, granting or revoking admins, and similar).
  - First admin: run `/larp op <username>` in the server console. Then grant more admins from `/ops/admins`.
  - Revoke an admin on `/ops/admins` and confirm their open `/ops` tab is refused on the next click, and that their in-game `/larp` admin commands are refused (not yet exercised in a live game session; the plugin re-reads the role per command).
  - All ops pages: accounts, teams, economy, events, schedule, audit.
  - A capture cycle, an auction, Ace Hunt, Gladiators, finale — from the web event controls.
- Website at all three widths (375, 768, 1280), plus DB-down and empty states.

## 9. Finale dress rehearsal

Run a full finale end-to-end at least once before the event:

1. `/larp finale start` — confirm bodies snapshotted, everyone pulled to spawn.
2. Capture stages 1 & 2 — confirm boss bars, payouts (idempotent).
3. Egg escape — carry, portal delivery, spectator conversion.
4. Restart mid-finale — confirm resume and egg return.
5. Mutual exclusion — capture/Ace Hunt/Gladiators blocked during finale.
6. Admin recovery — pause/resume/skip-stage/egg return/egg skip/stop.

## 10. Remaining human / infra-dependent items

- Final **roster, dates, start time, timezone and cutoff** — set via ops schedule page or in-game.
- The **built finale world** + exact coordinates for all events.
- Production **DB host, backups and a restore drill**.
- **Domain, TLS** (Caddy), **DNS**.
- **Resend** domain verification and a live-send smoke test.
- In-world **playtest** with real players.

## 11. Day-of checklist

- [ ] Fresh `pg_dump` backup
- [ ] Plugin version matches web expectations (`protocol_version` in heartbeat)
- [ ] All web roles re-granted after any migration
- [ ] Heartbeat shows online, TPS healthy, queue depth 0
- [ ] Schedule entries correct in ops
- [ ] Test one web command round-trip (money give/take on a test account)
- [ ] Resend email delivery confirmed
- [ ] Caddy serving HTTPS correctly
- [ ] Mobile and desktop spot-check on the live URL

## 12. Incident runbook

| Situation | Action |
|---|---|
| Plugin offline | Web reads continue working. Commands queue but won't process. Ops shows "Server offline". In-game commands remain the fallback |
| Web offline | Game is unaffected. Restart the web service |
| DB down | Plugin refuses joins, web shows stale data. Restart Postgres |
| Admin step-up email down | Plugin or Resend offline → sensitive website actions are unavailable (ordinary admin work is not affected). Use in-game commands |
| "Too many codes were requested" | An account asked for 6 admin codes within an hour (anti-guessing cap). Wait the minutes shown, or use in-game commands |
| Command EXPIRED "server restarted before this ran" | Plugin restarted between claiming and running it. Nothing changed; re-send if still wanted |
| Command stuck PENDING | Plugin not processing. Check heartbeat `processor_state`. Restart plugin if needed; commands expire after their TTL |
| Command OUTCOME_UNKNOWN | A crash during execution (non-money). Check the live game state and re-submit if needed. Money commands reconcile automatically via settlement keys (APPLIED or FAILED, never re-run) |
| Hidden balance leak suspected | Check `public_*` views for the account. Toggle visibility. Cached responses clear within ~3s via pulse |
