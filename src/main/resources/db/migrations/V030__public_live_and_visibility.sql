-- V030: public read model for the redesigned site, and team-total visibility on the web.
-- Back up the DB before running against real data. Grants live in scripts/create-*-roles.sh.

-- 1. Team standings respect `/larp visibility teamtotals hide` (economy_settings.team_totals_visible),
--    exactly like the in-game sidebar. When hidden, wealth, rank and gap are NULL and teams keep
--    their configured order. Same columns and types as V019/V026 (CREATE OR REPLACE keeps grants).
CREATE OR REPLACE VIEW public_team_standings AS
WITH totals AS (
    SELECT t.id, t.slug, t.display_name, t.color, t.sort_order,
           COALESCE(sum(w.balance), 0::numeric) AS total
    FROM teams t
    LEFT JOIN team_memberships m ON m.team_id = t.id
    LEFT JOIN account_participation p ON p.account_id = m.account_id AND p.competitor = true
    LEFT JOIN wallets w ON w.account_id = m.account_id AND p.competitor = true
    WHERE t.archived_at IS NULL
    GROUP BY t.id, t.slug, t.display_name, t.color, t.sort_order
), visible AS (
    SELECT COALESCE((SELECT team_totals_visible FROM economy_settings WHERE id = 1), true) AS on
)
SELECT totals.id AS team_id,
       totals.slug AS team_slug,
       totals.display_name AS team_name,
       totals.color AS team_color,
       CASE WHEN visible.on THEN totals.total::bigint END AS wealth,
       CASE WHEN visible.on THEN rank() OVER (ORDER BY totals.total DESC) END AS rank,
       CASE WHEN visible.on THEN (max(totals.total) OVER () - totals.total)::bigint END AS gap_to_leader
FROM totals CROSS JOIN visible
ORDER BY (CASE WHEN visible.on THEN totals.total END) DESC NULLS LAST, totals.sort_order;

-- 2. Live strip: what the game already shows every player, plus competition state. One row.
--    runtime->'public' is written by the plugin (RuntimeSnapshot); 'intel' is never exposed.
CREATE OR REPLACE VIEW public_live AS
SELECT h.beat_at,
       h.processor_state,
       COALESCE(h.runtime -> 'public', '{}'::jsonb) AS runtime,
       s.timezone,
       s.final_cutoff_at,
       s.frozen_at,
       s.results_published_at
FROM competition_state s
LEFT JOIN plugin_heartbeat h ON h.id = 1
WHERE s.id = 1;

-- 3. Schedule (admin-entered, informational).
CREATE OR REPLACE VIEW public_schedule AS
SELECT id, kind, label, starts_at, ends_at, NULLIF(notes, '') AS notes
FROM competition_schedule
ORDER BY starts_at NULLS LAST, label;

-- 4. Team wealth over time, hidden entirely while team totals are hidden.
CREATE OR REPLACE VIEW public_wealth_history AS
SELECT ss.taken_at, ss.team_id, t.slug AS team_slug, t.display_name AS team_name, t.color AS team_color,
       ss.wealth, ss.cause
FROM standings_snapshots ss
JOIN teams t ON t.id = ss.team_id AND t.archived_at IS NULL
WHERE COALESCE((SELECT team_totals_visible FROM economy_settings WHERE id = 1), true);

-- 5. Final results: the latest recorded version, only once published.
CREATE OR REPLACE VIEW public_results AS
SELECT r.version, r.team_id, t.slug AS team_slug, t.display_name AS team_name, t.color AS team_color,
       r.rank, r.wealth, r.tied, r.tiebreak_note, r.recorded_at, s.results_published_at
FROM competition_results r
JOIN teams t ON t.id = r.team_id
JOIN competition_state s ON s.id = 1 AND s.results_published_at IS NOT NULL
WHERE r.version = (SELECT max(version) FROM competition_results);
