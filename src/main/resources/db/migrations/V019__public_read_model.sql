-- Public read model: SQL views the website queries through a read-only role.
--
-- Hard privacy boundary: these views never select or join accounts.email,
-- accounts.password_hash, auth_email_challenges, auth_remember_sessions, or admin-audit
-- reason text. Standings definitions mirror the in-game /top and sidebar semantics
-- (competitors only; kills exclude event_kill and friendly fire). See
-- documentation/03-architecture/integration-contracts.md and the WEB-E spec.

-- Team wealth standings: sum of competitor members' wallet balances (offline included,
-- missing wallet counts as 0), ranked high to low. Matches /top teams + sidebar team wealth.
CREATE VIEW public_team_standings AS
SELECT t.id                                   AS team_id,
       t.slug                                 AS team_slug,
       t.display_name                         AS team_name,
       t.color                                AS team_color,
       COALESCE(SUM(w.balance), 0)            AS wealth,
       RANK() OVER (ORDER BY COALESCE(SUM(w.balance), 0) DESC) AS rank
FROM teams t
LEFT JOIN team_memberships m ON m.team_id = t.id
LEFT JOIN account_participation p ON p.account_id = m.account_id AND p.competitor = TRUE
LEFT JOIN wallets w ON w.account_id = m.account_id AND p.competitor = TRUE
GROUP BY t.id, t.slug, t.display_name, t.color, t.sort_order
ORDER BY wealth DESC, t.sort_order;

-- Player wealth standings: competitors only, ranked by balance. Matches /top money.
CREATE VIEW public_player_standings AS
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
ORDER BY w.balance DESC, a.username ASC;

-- Kill standings: non-event, non-friendly-fire kills where both killer and victim are
-- competitors. Matches /top kills.
CREATE VIEW public_kill_standings AS
SELECT k.killer_account_id                    AS account_id,
       a.username                             AS username,
       t.id                                   AS team_id,
       t.slug                                 AS team_slug,
       t.display_name                         AS team_name,
       t.color                                AS team_color,
       COUNT(*)                               AS kills,
       RANK() OVER (ORDER BY COUNT(*) DESC)   AS rank
FROM combat_kills k
INNER JOIN account_participation killer
        ON killer.account_id = k.killer_account_id AND killer.competitor = TRUE
INNER JOIN account_participation victim
        ON victim.account_id = k.victim_account_id AND victim.competitor = TRUE
INNER JOIN accounts a ON a.id = k.killer_account_id
LEFT JOIN team_memberships m ON m.account_id = k.killer_account_id
LEFT JOIN teams t ON t.id = m.team_id
WHERE k.event_kill = FALSE AND k.friendly_fire = FALSE
GROUP BY k.killer_account_id, a.username, t.id, t.slug, t.display_name, t.color
ORDER BY kills DESC, k.killer_account_id;

-- Team rosters: membership with tier, captain flag, and participation role.
CREATE VIEW public_team_roster AS
SELECT t.id                                   AS team_id,
       t.slug                                 AS team_slug,
       t.display_name                         AS team_name,
       t.color                                AS team_color,
       a.username                             AS username,
       ct.tier                                AS tier,
       (t.captain_account_id = m.account_id)  AS captain,
       COALESCE(p.competitor, FALSE)          AS competitor,
       COALESCE(p.spectator, FALSE)           AS spectator,
       m.sort_order                           AS member_order
FROM team_memberships m
INNER JOIN teams t ON t.id = m.team_id
INNER JOIN accounts a ON a.id = m.account_id
LEFT JOIN competitor_tiers ct ON ct.account_id = m.account_id
LEFT JOIN account_participation p ON p.account_id = m.account_id
ORDER BY t.sort_order, m.sort_order;

-- Daily capture completions (a point may appear more than once across days).
CREATE VIEW public_capture_history AS
SELECT c.day_key                              AS day_key,
       c.point_id                             AS point_id,
       c.capture_id                           AS capture_id,
       c.winning_team_id                      AS winning_team_id,
       t.slug                                 AS winning_team_slug,
       t.display_name                         AS winning_team_name,
       t.color                                AS winning_team_color,
       c.completed_at                         AS completed_at
FROM capture_day_completions c
LEFT JOIN teams t ON t.id = c.winning_team_id
ORDER BY c.completed_at DESC;

-- Ace Hunt scored deaths with display names (frontend derives placements from these events).
CREATE VIEW public_ace_hunt_results AS
SELECT d.session_id                           AS session_id,
       s.phase                                AS session_phase,
       s.hunt_started_at                      AS hunt_started_at,
       s.ended_at                             AS session_ended_at,
       d.ace_account_id                       AS ace_account_id,
       aa.username                            AS ace_username,
       at.display_name                        AS ace_team_name,
       at.color                               AS ace_team_color,
       d.killer_account_id                    AS killer_account_id,
       ka.username                            AS killer_username,
       kt.display_name                        AS killer_team_name,
       kt.color                               AS killer_team_color,
       d.hunt_scored                          AS hunt_scored,
       d.death_order                          AS death_order,
       d.died_at                              AS died_at
FROM ace_hunt_scored_deaths d
INNER JOIN ace_hunt_sessions s ON s.session_id = d.session_id
LEFT JOIN accounts aa ON aa.id = d.ace_account_id
LEFT JOIN teams at ON at.id = d.ace_team_id
LEFT JOIN accounts ka ON ka.id = d.killer_account_id
LEFT JOIN teams kt ON kt.id = d.killer_team_id
ORDER BY d.died_at DESC;

-- Gladiators fight outcomes with team names.
CREATE VIEW public_gladiator_results AS
SELECT f.session_id                           AS session_id,
       f.fight_id                             AS fight_id,
       f.fight_kind                           AS fight_kind,
       f.bout_index                           AS bout_index,
       f.team_a_id                            AS team_a_id,
       ta.display_name                        AS team_a_name,
       ta.color                               AS team_a_color,
       f.team_b_id                            AS team_b_id,
       tb.display_name                        AS team_b_name,
       tb.color                               AS team_b_color,
       f.winning_team_id                      AS winning_team_id,
       tw.display_name                        AS winning_team_name,
       tw.color                               AS winning_team_color,
       f.status                               AS status,
       f.started_at                           AS started_at,
       f.ended_at                             AS ended_at
FROM gladiator_fights f
LEFT JOIN teams ta ON ta.id = f.team_a_id
LEFT JOIN teams tb ON tb.id = f.team_b_id
LEFT JOIN teams tw ON tw.id = f.winning_team_id
ORDER BY f.session_id, f.bout_index;

-- Auction lot outcomes: winner, amount, status. No payment-proof internals
-- (payment_transaction_id, excluded_payer_ids, owed_account_id are intentionally omitted).
CREATE VIEW public_auction_lots AS
SELECT l.lot_id                               AS lot_id,
       l.session_id                           AS session_id,
       l.lot_number                           AS lot_number,
       l.theme                                AS theme,
       l.status                               AS status,
       l.high_bid                             AS high_bid,
       l.owed_amount                          AS owed_amount,
       l.high_bidder_account_id               AS winner_account_id,
       a.username                             AS winner_username,
       t.slug                                 AS winner_team_slug,
       t.display_name                         AS winner_team_name,
       t.color                                AS winner_team_color,
       l.opened_at                            AS opened_at,
       l.closed_at                            AS closed_at,
       l.paid_at                              AS paid_at,
       l.delivered_at                         AS delivered_at
FROM auction_lots l
LEFT JOIN accounts a ON a.id = l.high_bidder_account_id
LEFT JOIN team_memberships m ON m.account_id = l.high_bidder_account_id
LEFT JOIN teams t ON t.id = m.team_id
ORDER BY l.session_id, l.lot_number;

-- Public activity feed: successful money movements with typed labels, usernames, and amounts
-- only. No reasons/commands/admin actor detail, no emails. Admin adjustments surface as their
-- transaction type without free-text detail.
CREATE VIEW public_recent_activity AS
SELECT tx.id                                  AS transaction_id,
       tx.type                                AS type,
       tx.amount                              AS amount,
       sa.username                            AS source_username,
       da.username                            AS destination_username,
       tx.external_ref_kind                   AS ref_kind,
       tx.created_at                          AS created_at
FROM wallet_transactions tx
LEFT JOIN accounts sa ON sa.id = tx.source_account_id
LEFT JOIN accounts da ON da.id = tx.destination_account_id
WHERE tx.status = 'SUCCESS'
ORDER BY tx.created_at DESC;
