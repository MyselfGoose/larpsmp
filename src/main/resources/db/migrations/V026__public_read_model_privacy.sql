-- LarpSMP 2.0, Phase 0: make the public read model honour in-game balance visibility, present one
-- row per money event, hide archived teams, and expose the exact finale capture percent.
--
-- Leaking views are replaced IN PLACE (CREATE OR REPLACE keeps names, column order, types and the
-- reader's grants; new columns are appended). No compatibility path is left that still exposes a
-- hidden balance: an older website build fails closed instead of leaking.
--
-- Visibility rules mirror MoneyService.visibleCompetitorStandings / isBalanceVisible:
--   * economy_settings.player_balances_visible = FALSE hides every individual balance;
--   * an account in hidden_balance_accounts is hidden individually.
-- Team wealth stays public (it is the score); see documentation/06-roadmap/categories/04-platform.
--
-- The migration runner splits on ';' and cannot parse dollar-quoted bodies: no functions here.

-- Junk/dev teams can be archived instead of deleted; archived teams leave the public standings.
ALTER TABLE teams ADD COLUMN archived_at TIMESTAMPTZ NULL;

-- Exact finale capture reference (the boss bar's denominator), written by the plugin at enable.
ALTER TABLE finale_runtime ADD COLUMN capture_reference_millis BIGINT NULL
    CHECK (capture_reference_millis IS NULL OR capture_reference_millis > 0);

-- Team standings: non-archived teams only; adds the gap to the leader.
CREATE OR REPLACE VIEW public_team_standings AS
SELECT t.id                                          AS team_id,
       t.slug                                        AS team_slug,
       t.display_name                                AS team_name,
       t.color                                       AS team_color,
       COALESCE(SUM(w.balance), 0)::bigint           AS wealth,
       RANK() OVER (ORDER BY COALESCE(SUM(w.balance), 0) DESC) AS rank,
       (MAX(COALESCE(SUM(w.balance), 0)) OVER () - COALESCE(SUM(w.balance), 0))::bigint
                                                     AS gap_to_leader
FROM teams t
LEFT JOIN team_memberships m ON m.team_id = t.id
LEFT JOIN account_participation p ON p.account_id = m.account_id AND p.competitor = TRUE
LEFT JOIN wallets w ON w.account_id = m.account_id AND p.competitor = TRUE
WHERE t.archived_at IS NULL
GROUP BY t.id, t.slug, t.display_name, t.color, t.sort_order
ORDER BY wealth DESC, t.sort_order;

-- Player wealth standings: visible competitors only, ranked among themselves (as /top money).
CREATE OR REPLACE VIEW public_player_standings AS
SELECT w.account_id                           AS account_id,
       a.username                             AS username,
       t.id                                   AS team_id,
       t.slug                                 AS team_slug,
       t.display_name                         AS team_name,
       t.color                                AS team_color,
       ct.tier                                AS tier,
       w.balance                              AS balance,
       RANK() OVER (ORDER BY w.balance DESC)  AS rank
FROM wallets w
INNER JOIN accounts a ON a.id = w.account_id
INNER JOIN account_participation p ON p.account_id = w.account_id AND p.competitor = TRUE
LEFT JOIN team_memberships m ON m.account_id = w.account_id
LEFT JOIN teams t ON t.id = m.team_id
LEFT JOIN competitor_tiers ct ON ct.account_id = w.account_id
WHERE COALESCE((SELECT es.player_balances_visible FROM economy_settings es WHERE es.id = 1), TRUE)
  AND NOT EXISTS (SELECT 1 FROM hidden_balance_accounts h WHERE h.account_id = w.account_id)
ORDER BY w.balance DESC, a.username ASC;

-- Competitor directory without balances, so hidden players still appear in the player index and
-- on profiles. balance_visible says whether public_player_standings carries their balance.
CREATE VIEW public_competitors AS
SELECT a.id                                   AS account_id,
       a.username                             AS username,
       t.id                                   AS team_id,
       t.slug                                 AS team_slug,
       t.display_name                         AS team_name,
       t.color                                AS team_color,
       ct.tier                                AS tier,
       (COALESCE((SELECT es.player_balances_visible FROM economy_settings es WHERE es.id = 1), TRUE)
        AND NOT EXISTS (SELECT 1 FROM hidden_balance_accounts h WHERE h.account_id = a.id))
                                              AS balance_visible
FROM accounts a
INNER JOIN account_participation p ON p.account_id = a.id AND p.competitor = TRUE
LEFT JOIN team_memberships m ON m.account_id = a.id
LEFT JOIN teams t ON t.id = m.team_id
LEFT JOIN competitor_tiers ct ON ct.account_id = a.id
ORDER BY a.username;

-- Activity feed: ONE row per money event (parent rows only, so a kill is no longer listed two or
-- three times and teammates' cover payments, which reveal balances, are never public). Amounts of
-- balance-revealing types (ADD/REMOVE/SET/TRANSFER/REVERSAL) are NULL when either side is hidden.
-- Appended columns: victim_username (kills), amount_masked.
CREATE OR REPLACE VIEW public_recent_activity AS
SELECT tx.id                                  AS transaction_id,
       tx.type                                AS type,
       CASE WHEN tx.type IN ('ADD', 'REMOVE', 'SET', 'TRANSFER', 'REVERSAL')
                 AND (NOT COALESCE((SELECT es.player_balances_visible FROM economy_settings es
                                    WHERE es.id = 1), TRUE)
                      OR EXISTS (SELECT 1 FROM hidden_balance_accounts h
                                 WHERE h.account_id IN (tx.source_account_id, tx.destination_account_id)))
            THEN NULL
            ELSE tx.amount END                AS amount,
       sa.username                            AS source_username,
       da.username                            AS destination_username,
       tx.external_ref_kind                   AS ref_kind,
       tx.created_at                          AS created_at,
       va.username                            AS victim_username,
       (tx.type IN ('ADD', 'REMOVE', 'SET', 'TRANSFER', 'REVERSAL')
        AND (NOT COALESCE((SELECT es.player_balances_visible FROM economy_settings es
                           WHERE es.id = 1), TRUE)
             OR EXISTS (SELECT 1 FROM hidden_balance_accounts h
                        WHERE h.account_id IN (tx.source_account_id, tx.destination_account_id))))
                                              AS amount_masked
FROM wallet_transactions tx
LEFT JOIN accounts sa ON sa.id = tx.source_account_id
LEFT JOIN accounts da ON da.id = tx.destination_account_id
LEFT JOIN combat_kills k ON tx.type = 'DEATH_PAYMENT' AND k.death_id = tx.external_ref_id
LEFT JOIN accounts va ON va.id = k.victim_account_id
WHERE tx.status = 'SUCCESS'
  AND tx.parent_transaction_id IS NULL
ORDER BY tx.created_at DESC;

-- Finale live view: exact capture percent (floor(progress * 100 / reference), as the boss bar).
-- Falls back to the old 200000 ms default until the plugin has written the reference.
CREATE OR REPLACE VIEW public_finale_live AS
SELECT s.session_id                                      AS session_id,
       s.phase                                           AS phase,
       s.stage                                           AS stage,
       s.paused                                          AS paused,
       s.created_at                                      AS started_at,
       s.intermission_deadline                           AS intermission_deadline,
       CASE WHEN s.phase IN ('STAGE_ONE', 'STAGE_TWO') AND s.capture_point_index >= 0
            THEN s.capture_point_index + 1 END           AS capture_point,
       ct.slug                                           AS capture_team_slug,
       ct.display_name                                   AS capture_team_name,
       ct.color                                          AS capture_team_color,
       CASE WHEN s.phase IN ('STAGE_ONE', 'STAGE_TWO') AND s.capture_point_index >= 0
            THEN LEAST(100, GREATEST(0,
                 FLOOR(s.capture_progress_millis * 100.0
                       / COALESCE(r.capture_reference_millis, 200000))))::int END
                                                         AS capture_percent,
       CASE WHEN s.phase = 'EGG_ESCAPE' THEN s.egg_index END
                                                         AS egg_index,
       s.egg_state                                       AS egg_state,
       s.egg_delivered_count                             AS egg_delivered_count,
       ca.username                                       AS egg_carrier_username,
       s.egg_carry_deadline                              AS egg_carry_deadline,
       COALESCE(spec.usernames, ARRAY[]::text[])         AS spectator_usernames
FROM finale_runtime r
JOIN finale_sessions s ON s.session_id = r.active_session_id
LEFT JOIN teams ct ON ct.id = s.capture_owner
LEFT JOIN accounts ca ON ca.id = s.egg_carrier
LEFT JOIN LATERAL (
    SELECT array_agg(a.username ORDER BY a.username) AS usernames
    FROM finale_participants p
    JOIN accounts a ON a.id = p.account_id
    WHERE p.session_id = s.session_id AND p.state = 'SPECTATING_FINALE'
) spec ON TRUE;
-- public_competitors is granted to larpsmp_public_reader by scripts/create-public-reader.sh.
