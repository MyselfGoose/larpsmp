# LarpSMP — Operations & launch checklist

Practical, ordered steps to take LarpSMP from a green build to a live 5-day event. This is the
human/infra-dependent companion to the [final audit](../06-roadmap/final-audit.md); it does **not**
repeat the code-level feature status.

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
  password reset). Never send real email from a test run without authorization.
- **Node 20+** and a host for the Next.js site (`web/`).

## 2. Plugin configuration

1. Copy `.env.example` → `.env` and fill DB + Resend credentials (never commit it).
2. `dev-server/plugins/MoneyEvent/config.yml` is generated from `.env`; in production, review the real
   `config.yml` so every new key has a sane value. Finale keys (all have safe defaults):
   - `finale.world`, `finale.competitor-spawn` — **required** for the finale to start.
   - `finale.capture-points.{1,2,3}`, `finale.egg-spawns.{1..5}`, `finale.portal` — required for the
     capture stages and egg escape to actually progress (otherwise admins must `skip-stage` / `egg skip`).
   - `finale.intermission-seconds` (180), `finale.kit-price` (10), `finale.spawn-protection-seconds` (10),
     `finale.capture-speed-multiplier` (3), `finale.egg-carry-seconds` (120), `finale.egg-team-reward` (50).
   - `auth.auto-login-bound-uuid` (true) — remember-me auto-admit.
3. Build the finale world and capture the coordinates with the admin define commands
   (`/larp finale define world|spawn|point|egg|portal …`), then `/larp finale status` to confirm nothing
   is "incomplete". Save the per-life kit from an admin inventory with `/larp finale kit save`.

## 3. Database

1. **Back up first**: `pg_dump` the production database before the first start and before every later
   migration.
2. Migrations are applied automatically on plugin enable, in order, tracked in `schema_migrations`
   (current head **V025**). They are append-only; never edit an applied `Vxxx__*.sql`.
   - Do **not** apply migration SQL by hand with `psql -f` against a database the plugin also migrates:
     that creates the object without a `schema_migrations` row, and the next enable fails with
     "already exists". Let the plugin (MigrationRunner) own schema changes.
3. Verify after enable: `SELECT version FROM schema_migrations ORDER BY version;` ends at V025.

## 4. Public website (`web/`)

1. Create the read-only role (idempotent):
   ```bash
   LARPSMP_PUBLIC_READER_PASSWORD='<strong-password>' ./scripts/create-public-reader.sh
   ```
   It grants `SELECT` on the `public_*` views only (incl. `public_finale_live`) — never base tables, so
   emails, password hashes and email challenges stay unreachable. **Re-run it after any migration that
   adds or recreates a public view** (a recreated view is a new object and loses its grant).
2. Set `web/.env.local` (never commit): `DATABASE_URL` for the reader role, `PORT`, `HOST=0.0.0.0`.
3. `cd web && npm ci && npm run build && npm start` (binds `0.0.0.0:$PORT`). `/healthz` is a liveness
   probe. The site polls every few seconds and reads only the public views.

## 5. Pre-event verification (do these on staging, not production)

- `./gradlew build` green (plugin unit + DB-gated tests).
- `cd web && npm run typecheck && npm run lint && npm test && npm run build` green.
- Boot the dev Paper server; from the console exercise: signup → email verify → login → `/logout` →
  auto-admit on rejoin; a capture cycle; an auction; Ace Hunt; a Gladiators match; then the finale.
- Website against the reader role: home, standings, teams, players, events, activity, and
  `/events/finale` in both the idle and a live state; check mobile (375), tablet (768), desktop (1280),
  plus the DB-down and empty states.

## 6. Finale dress rehearsal (needs a Minecraft client — cannot be unit-tested)

Run a full finale end-to-end at least once before the event:

1. `/larp finale start` with all competitors; confirm bodies are snapshotted and everyone is pulled to
   the finale spawn, autosave frozen.
2. Capture stages 1 & 2: contest each of the three points; confirm the boss bar, the 25/50/75/100%
   chat, the ~3× speed, and the $50-per-point team payout (idempotent — no double pay on a retry).
3. Egg escape: pick up each of the five eggs (explicit interact), carry glow + boss-bar timer, portal
   delivery → team reward + the carrier becomes a spectator; death/disconnect/timeout returns the egg;
   the fifth delivery ends the finale and restores **everyone**, spectators included.
4. Restart mid-finale: confirm the session resumes (capture point/progress) and a carried egg returns
   to its spawn with glow cleared.
5. Mutual exclusion: confirm capture / Ace Hunt / Gladiators cannot start while the finale is live and
   vice-versa.
6. Admin recovery: `/larp finale pause|resume|skip-stage|egg return|egg skip|stop` behave and are logged.

## 7. Remaining human / infra-dependent launch items (not automatable here)

- Final **roster, dates, start time and cutoff** — intentionally not in code; set them before launch.
- The **built finale world** + the exact capture/egg/portal coordinates.
- Production **DB host, backups and a restore drill**; the reader role password.
- **Web hosting** (domain, TLS, process manager) and the reader `DATABASE_URL`.
- **Resend** domain verification and a live-send smoke with a real inbox (authorized).
- In-world **playtest** of combat feel, boss-bar/scoreboard legibility, and true multi-client
  concurrency — none of which can be verified without players and a client.
