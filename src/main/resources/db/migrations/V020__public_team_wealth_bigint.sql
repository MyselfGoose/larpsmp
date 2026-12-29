-- Make public_team_standings.wealth a true BIGINT.
--
-- In V019, wealth was COALESCE(SUM(w.balance), 0); SUM over bigint yields NUMERIC, which clients
-- receive as a string. Balances are whole dollars, so cast the sum to bigint: the column type now
-- honestly reflects the contract and drivers return an integer. Column name/order are unchanged.
--
-- A view's column types cannot change via CREATE OR REPLACE, so drop and recreate. No other view
-- depends on public_team_standings. DROP removes the reader's SELECT grant; reader grants are owned
-- by scripts/create-public-reader.sh (idempotent) -- re-run it after this migration. (The migration
-- runner splits on ';' and does not parse dollar-quoted blocks, so no DO $$...$$ here.)

DROP VIEW IF EXISTS public_team_standings;

CREATE VIEW public_team_standings AS
SELECT t.id                                          AS team_id,
       t.slug                                        AS team_slug,
       t.display_name                                AS team_name,
       t.color                                       AS team_color,
       COALESCE(SUM(w.balance), 0)::bigint           AS wealth,
       RANK() OVER (ORDER BY COALESCE(SUM(w.balance), 0) DESC) AS rank
FROM teams t
LEFT JOIN team_memberships m ON m.team_id = t.id
LEFT JOIN account_participation p ON p.account_id = m.account_id AND p.competitor = TRUE
LEFT JOIN wallets w ON w.account_id = m.account_id AND p.competitor = TRUE
GROUP BY t.id, t.slug, t.display_name, t.color, t.sort_order
ORDER BY wealth DESC, t.sort_order;
