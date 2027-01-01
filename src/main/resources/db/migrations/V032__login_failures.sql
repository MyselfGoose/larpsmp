-- V032: in-game password-guess counter per account.
-- Rows are one failed in-game login each; the plugin counts the recent ones before it spends time
-- hashing a guess, clears them on a successful login and prunes old ones. Back up the database
-- before the first start with this migration on real data.
CREATE TABLE IF NOT EXISTS account_login_failures (
    id          BIGSERIAL PRIMARY KEY,
    account_id  UUID NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    failed_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS account_login_failures_recent_idx
    ON account_login_failures (account_id, failed_at DESC);
