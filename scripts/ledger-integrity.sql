-- Read-only ledger integrity check. Every result row is a problem; no rows means the ledger is sound.
--   run:  scripts/backup-db.sh first is NOT needed (read-only), then
--         docker exec -i larpsmp-postgres psql -U larpsmp -d larpsmp -f - < scripts/ledger-integrity.sql
-- Checks, over SUCCESS rows that are not children of another row (children are per-leg detail of
-- a parent settlement row and must not be counted twice):
--   negative_wallet : a wallet below zero
--   tail_mismatch   : a wallet whose balance is not the last balance_after recorded for it
--   chain_gap       : a row whose balance_before is not the previous row's balance_after
-- Rows created in the very same instant have no sequence number; if chain_gap reports one of a
-- same-instant pair, compare the two created_at values before treating it as a lost write.
WITH sides AS (
  SELECT source_account_id AS acct, created_at, id, type, source_balance_before AS b, source_balance_after AS a
    FROM wallet_transactions WHERE status = 'SUCCESS' AND parent_transaction_id IS NULL AND source_account_id IS NOT NULL
  UNION ALL
  SELECT destination_account_id, created_at, id, type, destination_balance_before, destination_balance_after
    FROM wallet_transactions WHERE status = 'SUCCESS' AND parent_transaction_id IS NULL AND destination_account_id IS NOT NULL
), ord AS (
  SELECT acct, created_at, type, b, a,
         lag(a) OVER (PARTITION BY acct ORDER BY created_at, id) AS prev_a,
         row_number() OVER (PARTITION BY acct ORDER BY created_at DESC, id DESC) AS rn
    FROM sides
)
SELECT 'negative_wallet' AS problem, (SELECT username FROM accounts WHERE id = w.account_id) AS player,
       NULL::timestamptz AS at, w.balance AS expected, NULL::bigint AS found
  FROM wallets w WHERE w.balance < 0
UNION ALL
SELECT 'tail_mismatch', (SELECT username FROM accounts WHERE id = o.acct), o.created_at, o.a, w.balance
  FROM ord o JOIN wallets w ON w.account_id = o.acct WHERE o.rn = 1 AND o.a IS NOT NULL AND o.a <> w.balance
UNION ALL
SELECT 'chain_gap', (SELECT username FROM accounts WHERE id = acct), created_at, prev_a, b
  FROM ord WHERE prev_a IS NOT NULL AND b IS NOT NULL AND prev_a <> b
ORDER BY 1, 2, 3;
