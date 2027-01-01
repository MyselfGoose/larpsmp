-- V031: operator-editable platform policy, and linked visibility on the public read model.
-- Back up the database before the first start with this migration on real data.
-- The migration runner splits statements on a semicolon and cannot parse dollar-quoted bodies,
-- so there are no functions here and no semicolons inside comments or string literals.

-- 1. Policy table: key, value, who changed it and when. The plugin owns the catalog of valid keys
--    and values and falls back to its defaults for any missing row. Only the plugin writes here,
--    from the operator-only policy.set web command, and every change is also in the command audit.
CREATE TABLE IF NOT EXISTS platform_policy (
    key         TEXT PRIMARY KEY CHECK (key ~ '^[a-z0-9_.]{1,64}$'),
    value       TEXT NOT NULL CHECK (char_length(value) BETWEEN 1 AND 64),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by  UUID NULL REFERENCES accounts(id) ON DELETE SET NULL
);

-- 2. Linked visibility (default on): while team totals are hidden, individual balances and the
--    amounts of balance-revealing money events are hidden too. Otherwise visitors can add the
--    visible player balances up and recover the hidden team totals. The link is the policy
--    public.link_totals_and_players (missing row means on). Same columns and types as V026, so
--    CREATE OR REPLACE keeps names, column order and the reader's grants.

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
  AND (COALESCE((SELECT es.team_totals_visible FROM economy_settings es WHERE es.id = 1), TRUE)
       OR COALESCE((SELECT pp.value FROM platform_policy pp WHERE pp.key = 'public.link_totals_and_players'), 'true') <> 'true')
  AND NOT EXISTS (SELECT 1 FROM hidden_balance_accounts h WHERE h.account_id = w.account_id)
ORDER BY w.balance DESC, a.username ASC;

CREATE OR REPLACE VIEW public_competitors AS
SELECT a.id                                   AS account_id,
       a.username                             AS username,
       t.id                                   AS team_id,
       t.slug                                 AS team_slug,
       t.display_name                         AS team_name,
       t.color                                AS team_color,
       ct.tier                                AS tier,
       (COALESCE((SELECT es.player_balances_visible FROM economy_settings es WHERE es.id = 1), TRUE)
        AND (COALESCE((SELECT es.team_totals_visible FROM economy_settings es WHERE es.id = 1), TRUE)
             OR COALESCE((SELECT pp.value FROM platform_policy pp WHERE pp.key = 'public.link_totals_and_players'), 'true') <> 'true')
        AND NOT EXISTS (SELECT 1 FROM hidden_balance_accounts h WHERE h.account_id = a.id))
                                              AS balance_visible
FROM accounts a
INNER JOIN account_participation p ON p.account_id = a.id AND p.competitor = TRUE
LEFT JOIN team_memberships m ON m.account_id = a.id
LEFT JOIN teams t ON t.id = m.team_id
LEFT JOIN competitor_tiers ct ON ct.account_id = a.id
ORDER BY a.username;

CREATE OR REPLACE VIEW public_recent_activity AS
SELECT tx.id                                  AS transaction_id,
       tx.type                                AS type,
       CASE WHEN tx.type IN ('ADD', 'REMOVE', 'SET', 'TRANSFER', 'REVERSAL')
                 AND (NOT COALESCE((SELECT es.player_balances_visible FROM economy_settings es
                                    WHERE es.id = 1), TRUE)
                      OR (NOT COALESCE((SELECT es.team_totals_visible FROM economy_settings es WHERE es.id = 1), TRUE)
                          AND COALESCE((SELECT pp.value FROM platform_policy pp WHERE pp.key = 'public.link_totals_and_players'), 'true') = 'true')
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
             OR (NOT COALESCE((SELECT es.team_totals_visible FROM economy_settings es WHERE es.id = 1), TRUE)
                 AND COALESCE((SELECT pp.value FROM platform_policy pp WHERE pp.key = 'public.link_totals_and_players'), 'true') = 'true')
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
