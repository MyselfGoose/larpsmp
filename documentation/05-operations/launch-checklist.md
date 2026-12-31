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
  password reset, admin MFA). Never send real email from a test run without authorization.
- **Node 20+** and a host for the Next.js site (`web/`).
- **Caddy** for HTTPS termination and reverse proxy.

## 2. Plugin configuration

1. Copy `.env.example` → `.env` and fill DB + Resend credentials (never commit it).
2. `dev-server/plugins/MoneyEvent/config.yml` is generated from `.env`; in production, review the real
   `config.yml` so every new key has a sane value.
3. All event-specific config (finale world, capture points, spawn points, etc.) must be set via in-game
   define commands before the event.
4. `auth.auto-login-bound-uuid` (true) — remember-me auto-admit.

## 3. Database

1. **Back up first**: `pg_dump` the production database before the first start and before every later
   migration.
2. Migrations are applied automatically on plugin enable, in order, tracked in `schema_migrations`
   (current head **V029**). They are append-only; never edit an applied `Vxxx__*.sql`.
   - Do **not** apply migration SQL by hand with `psql`.
3. Verify after enable: `SELECT version FROM schema_migrations ORDER BY version;` ends at V029.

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

**Re-run it after any migration that adds or recreates a view or table the roles need.**

## 5. Website (`web/`)

1. Set `web/.env.local` (never commit):
   - `DATABASE_URL` — public reader role
   - `DATABASE_AUTH_URL` — web_auth role
   - `DATABASE_APP_URL` — web_app role
   - `SITE_ORIGIN` — the public URL (e.g. `https://larpsmp.example.com`)
2. Build and start:
   ```bash
   cd web && npm ci && npm run build && npm start
   ```
   Next.js binds to `127.0.0.1:3000` (not `0.0.0.0`). Caddy is the only public listener.

## 6. Caddy reverse proxy

Caddy provides automatic HTTPS. Example `Caddyfile`:

```
larpsmp.example.com {
    reverse_proxy localhost:3000
    header X-Forwarded-Proto https
}
```

Caddy overwrites `X-Forwarded-*` headers, preventing spoofing.

## 7. systemd (recommended)

Create service units for:
- `larpsmp-web.service` — `npm start` in `web/`, restart on failure
- Paper server (if not already managed)

Startup order: PostgreSQL → Paper plugin (runs migrations) → `create-web-roles.sh` → web.

## 8. Pre-event verification

- `./gradlew build` green (plugin: 240+ tests).
- `cd web && npm run typecheck && npm run lint && npm test && npm run build` green (web: 18+ tests).
- Boot the dev Paper server; exercise:
  - Signup → email verify → login → `/logout` → auto-admit on rejoin.
  - Web login at `/login`, player dashboard at `/me`.
  - Admin elevation via email code at `/ops/elevate`.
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
| Admin email MFA down | Plugin or Resend offline → admin elevation unavailable. Use in-game commands |
| Command stuck PENDING | Plugin not processing. Check heartbeat `processor_state`. Restart plugin if needed; commands expire after their TTL |
| Command OUTCOME_UNKNOWN | A crash during execution. Check the live game state and re-submit if needed. Money commands reconcile automatically via settlement keys |
| Hidden balance leak suspected | Check `public_*` views for the account. Toggle visibility. Cached responses clear within ~3s via pulse |
