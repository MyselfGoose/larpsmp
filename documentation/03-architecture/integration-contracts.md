# Integration contracts

**Status:** Cross-system contracts for economy, auth, teams, and events. Auth + teams + wallets + death settlement + kill attribution + capture payouts + auction payment proof realized; Ace Hunt uses kill-money event scope (no dollar prize payout in v1). Gladiators uses kill-money event scope `gladiators` and idempotent placement payouts via `processGladiatorPrize` (`EVENT_REWARD` / settlement kind `GLADIATOR`). Public website read model (WEB-E) realized: nine `public_*` views + read-only role `larpsmp_public_reader` (see §6).

## 1. Account integration

Auth should give economy:

| Capability | Why |
|------------|-----|
| Permanent account ID | Wallet ownership key |
| Current Minecraft username | Commands / display |
| Whether fully authenticated | Block `/pay` before auth finishes |
| Lookup by username including offline | `/pay`, admin tools |

Economy must not:

- Allow `/pay` before authentication completes
- Grant a second starting balance after a username change
- Let a player access someone else’s wallet
- Treat a returning $0 competitor as a brand-new player

## 2. Team integration

Economy queries teams for:

- Current team of a player
- All members of a team (four, including offline)
- Player tier
- Whether someone is a competitor (`TeamService.isCompetitor` / `competitorsOf`)
- Whether someone is a spectator (`TeamService.isSpectator`)
- Whether someone is a plugin admin (`AccountAdminService.isPluginAdminAccount`)

Teams remains source of truth; economy does not copy the roster into a second membership table.

## 3. Event integration (stable IDs)

Agree identifiers for:

- Capture completions (`captureId`)
- Gladiator / Ace Hunt prizes
- Auctions / lots
- Rescue activations
- Deaths (`deathId`)

Stable IDs prevent double rewards on retry or restart.

### Kill → economy

Attribution system sends a confirmed payload (victim, killer, tier, teams, cause, evidence, `deathId`). Economy settles money or no-ops (friendly fire, kill money off, duplicate id).

### Capture → economy

Capture system sends `captureId`, point id, winning team, amount, time. Economy splits $50 once.

### Auction → economy

**Implemented:** available balance check and bid validation in `AuctionService`; winner settles via `/auction pay` (exact owed amount to configured host, default `auctionhost`, changeable via `/larp auction payee`); ledger type `AUCTION_PAYMENT` plus idempotent `economy_settlements` kind `AUCTION` + `lotId`. Peer `/pay` does not settle lots. Payee is durable in `auction_runtime.payment_username` (mirrored to `config.yml`). No escrow. Item delivery stays outside economy (manual handoff; optional `/larp auction delivered` tracking).

## 4. Shared wiring

Coordinate edits to:

- `MoneyEventPlugin` (wiring)
- Command registration / `plugin.yml`
- Database initialization / migrations
- Configuration / permissions
- Sidebar / player-list controllers (scoreboards overwrite each other if two systems fight)

## 5. System ownership

| System | Primary package |
|--------|-----------------|
| Wallets, `/pay`, admin money, logs, splits, death settlement, rescue, money UI | `wallet/` |
| Auth, kill attribution, capture detection, event state | `auth/`, `combat/`, `capture/`, event packages |
| Teams admin CRUD | `team/` |

## 6. Public website read model (WEB-E)

The public website never queries operational tables directly. It reads a stable set of PostgreSQL **views** through a dedicated **read-only role**, so secrets stay unreachable and standings rules live in one place.

**Migration:** `V019__public_read_model.sql`. All views are prefixed `public_` and are the only published surface; their column names are the stable contract (consumers select named columns, never `*`).

| View | Columns (stable) | Semantics / source of truth |
|------|------------------|-----------------------------|
| `public_team_standings` | `team_id, team_slug, team_name, team_color, wealth (bigint), rank` | Sum of **competitor** members' wallet balances (offline included, missing wallet = 0), `RANK()` high→low. Matches `/top teams` + sidebar team wealth. `wealth` is cast to `bigint` (V020) so clients receive an integer, not a `numeric` string. |
| `public_player_standings` | `account_id, username, team_id, team_slug, team_name, team_color, tier, balance, rank` | **Competitors only**, ranked by balance. Matches `/top money`. |
| `public_kill_standings` | `account_id, username, team_id, team_slug, team_name, team_color, kills, rank` | Kills where `event_kill = FALSE AND friendly_fire = FALSE` and **both** killer and victim are competitors. Matches `/top kills`. |
| `public_team_roster` | `team_id, team_slug, team_name, team_color, username, tier, captain, competitor, spectator, member_order` | Team membership truth. |
| `public_capture_history` | `day_key, point_id, capture_id, winning_team_id, winning_team_slug, winning_team_name, winning_team_color, completed_at` | Daily capture completions (`capture_day_completions`). |
| `public_ace_hunt_results` | `session_id, session_phase, hunt_started_at, session_ended_at, ace_account_id, ace_username, ace_team_name, ace_team_color, killer_account_id, killer_username, killer_team_name, killer_team_color, hunt_scored, death_order, died_at` | Ace Hunt scored deaths; frontend derives placements. |
| `public_gladiator_results` | `session_id, fight_id, fight_kind, bout_index, team_a_id, team_a_name, team_a_color, team_b_id, team_b_name, team_b_color, winning_team_id, winning_team_name, winning_team_color, status, started_at, ended_at` | Gladiators fight outcomes. |
| `public_auction_lots` | `lot_id, session_id, lot_number, theme, status, high_bid, owed_amount, winner_account_id, winner_username, winner_team_slug, winner_team_name, winner_team_color, opened_at, closed_at, paid_at, delivered_at` | Lot outcomes. **No** payment-proof internals (`payment_transaction_id`, `excluded_payer_ids`, `owed_account_id` omitted). |
| `public_recent_activity` | `transaction_id, type, amount, source_username, destination_username, ref_kind, created_at` | Successful (`status = 'SUCCESS'`) money movements with typed labels, usernames and amounts only. **No** reasons, commands, admin actor detail, or emails. |

**Privacy boundary (hard):** no view selects or joins `accounts.email`, `accounts.password_hash`, `auth_email_challenges`, `auth_remember_sessions`, or admin-audit reason text. Enforced by a test (`PublicReadModelTest`) that greps every `pg_get_viewdef` for these tokens.

**Reader role:** `larpsmp_public_reader`, created idempotently by `scripts/create-public-reader.sh` (admin creds from `.env`, reader password from `LARPSMP_PUBLIC_READER_PASSWORD`). Granted `CONNECT` on the database, `USAGE` on schema `public`, and `SELECT` on the nine `public_*` views **only** — no access to base tables. The website connects with a separate reader connection string (`DATABASE_URL`). The WEB-F standings site (`web/`, Next.js) consumes these views exclusively. A migration that drops and recreates a granted view (e.g. V020) removes its grant, so **re-run `create-public-reader.sh` after applying migrations**; it is idempotent. Later features (WEB-H finale views) extend the view set and the grant script; the column contracts above do not change once published.
