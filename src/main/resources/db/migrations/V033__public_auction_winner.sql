-- V033: the public auction view named the wrong winner in two cases.
--  * When the top bidder forfeited and the lot was offered to the next bidder, the view kept showing the
--    original top bidder. The team that owes / paid is owed_account_id, so that is the winner once the lot is
--    awaiting payment, paid or delivered.
--  * An unsold lot still showed its last high bid and bidder as if it had sold. It now shows neither.
-- Open and countdown lots keep showing the current leader. Same columns and types as V019, so grants stay.
CREATE OR REPLACE VIEW public_auction_lots AS
SELECT l.lot_id                               AS lot_id,
       l.session_id                           AS session_id,
       l.lot_number                           AS lot_number,
       l.theme                                AS theme,
       l.status                               AS status,
       CASE WHEN l.status = 'UNSOLD' THEN NULL ELSE l.high_bid END AS high_bid,
       l.owed_amount                          AS owed_amount,
       w.account_id                           AS winner_account_id,
       a.username                             AS winner_username,
       t.slug                                 AS winner_team_slug,
       t.display_name                         AS winner_team_name,
       t.color                                AS winner_team_color,
       l.opened_at                            AS opened_at,
       l.closed_at                            AS closed_at,
       l.paid_at                              AS paid_at,
       l.delivered_at                         AS delivered_at
FROM auction_lots l
CROSS JOIN LATERAL (
    SELECT CASE
               WHEN l.status IN ('AWAITING_PAYMENT', 'PAID', 'DELIVERED') THEN l.owed_account_id
               WHEN l.status = 'UNSOLD' THEN NULL
               ELSE l.high_bidder_account_id
           END AS account_id
) w
LEFT JOIN accounts a ON a.id = w.account_id
LEFT JOIN team_memberships m ON m.account_id = w.account_id
LEFT JOIN teams t ON t.id = m.team_id
ORDER BY l.session_id, l.lot_number;
