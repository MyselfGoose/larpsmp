-- Labelled dev fixtures for design prototypes and privacy checks (LarpSMP 2.0, Phase 0).
-- Run through scripts/seed-dev-fixtures.sh, never directly: the wrapper sets :allow_db.
--
-- Every row this script creates is recognisable as a fixture:
--   accounts:     email fixture+<name>@fixture.invalid, password_hash 'fixture:no-login'
--                 (not a PHC string, so nobody can log in as a fixture player)
--   ids:          md5('fixture:...')::uuid, deterministic, so re-running is idempotent
--   ledger rows:  reason 'fixture: ...';  death ids 'fixture-death-...'
--   captures:     day keys 'fixture-day-N'
-- It also ARCHIVES (teams.archived_at, V026) every team except blue/red/yellow that has no
-- members, which hides test-suite leftovers from the public site without deleting them.
-- Existing accounts are never modified; blue/red/yellow get fixture captains.

\set ON_ERROR_STOP on

SELECT (current_database() ~ '_dev$' OR current_database() = :'allow_db') AS fixture_db_ok \gset
\if :fixture_db_ok
\else
  \echo 'REFUSING: database name must end in _dev, or LARPSMP_FIXTURES_CONFIRM_DB must equal it.'
  \quit
\endif

BEGIN;

CREATE TEMP TABLE fx_players (name TEXT, team_slug TEXT, tier SMALLINT, member_order INT,
                              balance BIGINT, captain BOOLEAN) ON COMMIT DROP;
INSERT INTO fx_players VALUES
  ('ana',  'blue',   1, 0, 420, TRUE),  ('tom',  'blue',   2, 1, 260, FALSE),
  ('kai',  'blue',   3, 2, 180, FALSE), ('mira', 'blue',   4, 3, 245, FALSE),
  ('rex',  'red',    1, 0, 510, TRUE),  ('juno', 'red',    2, 1, 300, FALSE),
  ('otto', 'red',    3, 2, 150, FALSE), ('lena', 'red',    4, 3, 280, FALSE),
  ('ivy',  'yellow', 1, 0, 390, TRUE),  ('sol',  'yellow', 2, 1, 210, FALSE),
  ('bram', 'yellow', 3, 2, 175, FALSE), ('nia',  'yellow', 4, 3, 205, FALSE);

CREATE TEMP VIEW fx_ids AS
SELECT p.*, md5('fixture:account:' || p.name)::uuid AS account_id, t.id AS team_id
FROM fx_players p JOIN teams t ON t.slug = p.team_slug;

INSERT INTO accounts (id, username, email, password_hash, email_verified, created_at, updated_at)
SELECT account_id, name, 'fixture+' || name || '@fixture.invalid', 'fixture:no-login', TRUE,
       NOW() - INTERVAL '3 days', NOW()
FROM fx_ids
ON CONFLICT DO NOTHING;

INSERT INTO account_minecraft_identities (id, account_id, minecraft_uuid, minecraft_name, bound_at)
SELECT md5('fixture:identity:' || name)::uuid, account_id, md5('fixture:mc:' || name)::uuid, name,
       NOW() - INTERVAL '3 days'
FROM fx_ids
ON CONFLICT DO NOTHING;

INSERT INTO wallets (account_id, balance, starting_balance_granted)
SELECT account_id, balance, TRUE FROM fx_ids
ON CONFLICT (account_id) DO UPDATE SET balance = EXCLUDED.balance, starting_balance_granted = TRUE,
                                       updated_at = NOW();

INSERT INTO account_participation (account_id, competitor, spectator)
SELECT account_id, TRUE, FALSE FROM fx_ids
ON CONFLICT (account_id) DO UPDATE SET competitor = TRUE, spectator = FALSE, updated_at = NOW();

INSERT INTO team_memberships (team_id, account_id, sort_order)
SELECT team_id, account_id, member_order FROM fx_ids
ON CONFLICT DO NOTHING;

INSERT INTO competitor_tiers (account_id, tier)
SELECT account_id, tier FROM fx_ids
ON CONFLICT (account_id) DO UPDATE SET tier = EXCLUDED.tier, updated_at = NOW();

UPDATE teams t SET captain_account_id = f.account_id, updated_at = NOW()
FROM fx_ids f WHERE f.captain AND f.team_id = t.id;

-- One individually hidden player (kai), to exercise masking.
INSERT INTO hidden_balance_accounts (account_id)
SELECT account_id FROM fx_ids WHERE name = 'kai'
ON CONFLICT DO NOTHING;

-- Ledger: starting grants, kills, capture rewards, a transfer and an admin adjustment.
-- Shapes match the plugin: single-wallet changes (STARTING_BALANCE/ADD/REMOVE/SET) set only the
-- source account; rewards and kill credits set only the destination.
CREATE TEMP TABLE fx_ledger (key TEXT, type TEXT, amount BIGINT, src TEXT, dst TEXT, ref_kind TEXT,
                             ref_id TEXT, hours_ago INT) ON COMMIT DROP;
INSERT INTO fx_ledger
SELECT 'start:' || name, 'STARTING_BALANCE', 200, name, NULL, '', '', 72 FROM fx_players;
INSERT INTO fx_ledger VALUES
  ('kill:1', 'DEATH_PAYMENT',   30, NULL,   'rex',  'DEATH',   'fixture-death-1', 60),
  ('kill:2', 'DEATH_PAYMENT',   50, NULL,   'ana',  'DEATH',   'fixture-death-2', 50),
  ('kill:3', 'DEATH_PAYMENT',   20, NULL,   'ivy',  'DEATH',   'fixture-death-3', 30),
  ('kill:4', 'DEATH_PAYMENT',   30, NULL,   'juno', 'DEATH',   'fixture-death-4', 6),
  ('cap:1',  'CAPTURE_REWARD',  50, NULL,   'ana',  'CAPTURE', 'fixture-day-1',   48),
  ('cap:2',  'CAPTURE_REWARD',  50, NULL,   'rex',  'CAPTURE', 'fixture-day-2',   24),
  ('cap:3',  'CAPTURE_REWARD',  50, NULL,   'ivy',  'CAPTURE', 'fixture-day-3',   2),
  ('pay:1',  'TRANSFER',        25, 'kai',  'tom',  '',        '',                12),
  ('adm:1',  'ADD',             15, 'lena', NULL,   '',        '',                3);

INSERT INTO wallet_transactions (id, type, status, amount, reason, source_account_id,
                                 destination_account_id, external_ref_kind, external_ref_id,
                                 created_at)
SELECT md5('fixture:tx:' || l.key)::uuid, l.type, 'SUCCESS', l.amount, 'fixture: ' || l.key,
       (SELECT account_id FROM fx_ids WHERE name = l.src),
       (SELECT account_id FROM fx_ids WHERE name = l.dst),
       l.ref_kind, l.ref_id, NOW() - make_interval(hours => l.hours_ago)
FROM fx_ledger l
ON CONFLICT (id) DO UPDATE SET source_account_id = EXCLUDED.source_account_id,
                               destination_account_id = EXCLUDED.destination_account_id;

INSERT INTO combat_kills (death_id, victim_account_id, killer_account_id, cause, evidence,
                          event_kill, friendly_fire, settlement_outcome, created_at)
SELECT v.death_id, (SELECT account_id FROM fx_ids WHERE name = v.victim),
       (SELECT account_id FROM fx_ids WHERE name = v.killer), 'MELEE', 'fixture', FALSE, FALSE,
       'PAID', NOW() - make_interval(hours => v.hours_ago)
FROM (VALUES ('fixture-death-1', 'tom',  'rex',  60), ('fixture-death-2', 'otto', 'ana', 50),
             ('fixture-death-3', 'lena', 'ivy',  30), ('fixture-death-4', 'sol',  'juno', 6))
     AS v(death_id, victim, killer, hours_ago)
ON CONFLICT (death_id) DO NOTHING;

-- Captures: one completed point per fixture day.
INSERT INTO capture_sessions (capture_id, point_id, status, owning_team_id, progress_millis,
                              reference_full_millis, day_key, winning_team_id, settlement_outcome,
                              started_at, updated_at, completed_at)
SELECT md5('fixture:capture:' || c.day_key)::uuid, c.point_id, 'COMPLETED', t.id, 200000, 200000,
       c.day_key, t.id, 'PAID', NOW() - make_interval(hours => c.hours_ago + 1),
       NOW() - make_interval(hours => c.hours_ago), NOW() - make_interval(hours => c.hours_ago)
FROM (VALUES ('fixture-day-1', 'alpha', 'blue', 48), ('fixture-day-2', 'bravo', 'red', 24),
             ('fixture-day-3', 'alpha', 'yellow', 2)) AS c(day_key, point_id, team_slug, hours_ago)
JOIN teams t ON t.slug = c.team_slug
ON CONFLICT (capture_id) DO NOTHING;

INSERT INTO capture_day_completions (day_key, point_id, capture_id, winning_team_id, completed_at)
SELECT s.day_key, s.point_id, s.capture_id, s.winning_team_id, s.completed_at
FROM capture_sessions s WHERE s.day_key LIKE 'fixture-day-%'
ON CONFLICT DO NOTHING;

-- Hide test-suite leftover teams (empty, not one of the three competition teams).
UPDATE teams t SET archived_at = NOW()
WHERE t.archived_at IS NULL
  AND t.slug NOT IN ('blue', 'red', 'yellow')
  AND NOT EXISTS (SELECT 1 FROM team_memberships m WHERE m.team_id = t.id);

COMMIT;

SELECT team_name, wealth, rank, gap_to_leader FROM public_team_standings;
