-- Admin control over whether other players can see personal balances.

ALTER TABLE economy_settings
    ADD COLUMN player_balances_visible BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE hidden_balance_accounts (
    account_id  UUID PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
    hidden_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
