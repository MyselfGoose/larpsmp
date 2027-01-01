<!-- goose:begin -->
# LarpSMP (MoneyEvent) project notes
Paper 1.21.11 plugin `com.larpsmp.moneyevent` (Java 21 via Gradle toolchain, PostgreSQL + HikariCP, Argon2/BouncyCastle, Resend email) for a 5-day, 12-player Minecraft money competition, plus a Next.js public site in `web/`. Rules, architecture and roadmap live in `documentation/` (start at `documentation/README.md`); `docs/` only redirects there.

## Commands
- Plugin build + tests: `./gradlew build` (JUnit 5; many tests need Postgres via `LARPSMP_TEST_JDBC_URL`, default `jdbc:postgresql://127.0.0.1:5433/larpsmp_test`, auto-created; the suite refuses any DB not named `*_test`). Single class: `./gradlew test --tests 'com.larpsmp.moneyevent.<pkg>.<Class>'`.
- Local server + Docker Postgres/pgAdmin: `./scripts/dev-server.sh` (installs packages via pacman and may need sudo: never run it without asking).
- Web (`web/`): `npm run dev | build | lint | typecheck | test`.
- System Java is 17; Gradle auto-provisions JDK 21 into `~/.gradle/jdks`. Don't change JAVA_HOME or install JDKs without asking.

## Architecture map (`src/main/java/com/larpsmp/moneyevent/`)
auth, wallet, team, playerstate, combat, capture, spawn, auction, acehunt, gladiator, finale, display, notification, email, config, command, db. Postgres schema via ordered SQL in `src/main/resources/db/migrations/` (currently V001-V033).

## Project safety rules
- Bukkit/Paper threading: world/entity/inventory/player state only on the main thread. JDBC and HTTP (Resend) off the main thread (existing `ExecutorService`/`CompletableFuture` pattern), then hop back with `runTask`. Never block the main thread on a DB call. Check `isPrimaryThread()` assumptions when touching shared state.
- Money and settlement paths must be idempotent and concurrency-safe (payouts, auctions, kill settlement, capture sessions, restarts mid-session). Prefer transactions and unique constraints over in-memory flags; add a test for any change here.
- Migrations are append-only: never edit an applied `Vxxx__*.sql`; add the next number. Back up the DB before running a new migration against real data.
- Config reliability: new keys need defaults and must survive missing/old `config.yml`; `dev-server/plugins/MoneyEvent/config.yml` is generated from `.env`.
- Never read or print `.env`, `web/.env.local` or anything holding DB/Resend credentials. `.env.example` files are fine.
- Event handlers: be deliberate about priority, `ignoreCancelled`, and cancellation; unregister/clean up tasks on disable.

## Workflow (chosen at onboarding)
- Methodology: Matt Pocock skills (plugin enabled locally). Specs, tickets, roadmap and status notes live in `documentation/06-roadmap/` on the developer's machine only (git-ignored, not on the remote). If present, follow `status.md` and `sequencing.md`; use `goose-roadmap` for sequential execution, updating `status.md`/`progress.md`.
- Use `qa-engineer` for gameplay/regression scenarios and `security-auditor` for auth, sessions, tokens, public read model and anything exposed on the website. Not needed for trivial edits.
- Frontend (`web/`): Impeccable skills (local fork, no hooks) enabled for app-UI work via `goose-ui`. Playwright MCP is configured for `web/` only (needs `npm run dev`); never for the plugin.
- Gameplay can't be fully unit-tested (sidebar UI, live damage/occupancy, boss bars): say plainly what was not verified in-world.
<!-- goose:end -->
- Public changelog: `/updates` is fed by the hand-written, validated `web/src/content/updates.json` (guide: `documentation/04-development/changelog.md`). When work a player, spectator or admin would notice is committed, add or extend an entry in the same change (omit `throughCommit` until the commit exists; `npm run changelog:check` audits the ones that have it). Never generate entries from commit messages, invent dates, mark a milestone as a release, or bump versions or create tags without the user's OK.
