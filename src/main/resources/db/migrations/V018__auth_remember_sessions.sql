-- Remember-me sessions: persist authenticated trust across disconnects and restarts
-- until the player logs out or trust is revoked. The connecting Minecraft UUID is the
-- only presenter; this table never stores passwords, password hashes, or email addresses.

CREATE TABLE auth_remember_sessions (
    id              UUID PRIMARY KEY,
    account_id      UUID NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    minecraft_uuid  UUID NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_used_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    revoked_at      TIMESTAMPTZ NULL,
    revoke_reason   TEXT NULL,
    CONSTRAINT auth_remember_sessions_revoke_reason_valid
        CHECK (revoke_reason IS NULL OR revoke_reason IN
            ('logout', 'password_reset', 'admin', 'rebind', 'replaced'))
);

-- At most one active (unrevoked) session per Minecraft profile at a time.
CREATE UNIQUE INDEX auth_remember_sessions_active_uuid_unique
    ON auth_remember_sessions (minecraft_uuid)
    WHERE revoked_at IS NULL;

-- Fast revoke-all-for-account on password reset / admin / portable rebind.
CREATE INDEX auth_remember_sessions_active_account_idx
    ON auth_remember_sessions (account_id)
    WHERE revoked_at IS NULL;
