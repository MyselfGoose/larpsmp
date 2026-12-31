-- LarpSMP 2.0, Phase 2: web authentication infrastructure.
--
-- Web sessions with server-side token hashing, idle/absolute expiry, and plugin-only
-- MFA columns. Rate-limiting attempts table. Email challenge purpose extended for
-- web admin MFA.
--
-- Back up the database before applying this migration.

-- Web sessions: server-side, token stored as a SHA-256 hash only.
-- mfa_verified_at and step_up_at are written exclusively by the plugin (the web roles
-- cannot INSERT or UPDATE them), so a compromised web host cannot mint elevated sessions.
CREATE TABLE web_sessions (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id          UUID NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    token_hash          TEXT NOT NULL,
    command_verifier    TEXT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_seen_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    idle_expires_at     TIMESTAMPTZ NOT NULL,
    absolute_expires_at TIMESTAMPTZ NOT NULL,
    mfa_verified_at     TIMESTAMPTZ NULL,
    step_up_at          TIMESTAMPTZ NULL,
    revoked_at          TIMESTAMPTZ NULL,
    revoke_reason       TEXT NULL,
    ua_summary          TEXT NULL,
    ip_hash             TEXT NULL,
    CONSTRAINT web_sessions_revoke_reason_valid
        CHECK (revoke_reason IS NULL OR revoke_reason IN
            ('logout', 'password_reset', 'admin', 'expired'))
);

CREATE UNIQUE INDEX web_sessions_token_hash_unique ON web_sessions (token_hash);

CREATE INDEX web_sessions_account_active_idx
    ON web_sessions (account_id, created_at DESC)
    WHERE revoked_at IS NULL;

-- Rate limiting: DB-backed so restarts don't reset counters.
CREATE TABLE web_auth_attempts (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    identifier      TEXT NOT NULL,
    ip_hash         TEXT NOT NULL,
    attempted_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    success         BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX web_auth_attempts_identifier_ip_idx
    ON web_auth_attempts (identifier, ip_hash, attempted_at DESC);

CREATE INDEX web_auth_attempts_ip_idx
    ON web_auth_attempts (ip_hash, attempted_at DESC);

-- Extend email challenge purposes to include web admin MFA.
-- Drop the old CHECK and add a new one that includes WEB_ADMIN_MFA.
ALTER TABLE auth_email_challenges
    DROP CONSTRAINT auth_email_challenges_purpose_check;

ALTER TABLE auth_email_challenges
    ADD CONSTRAINT auth_email_challenges_purpose_check
        CHECK (purpose IN ('SIGNUP_VERIFY', 'PASSWORD_RESET', 'USERNAME_RECOVERY', 'WEB_ADMIN_MFA'));

-- Optional: add web_session_id to email challenges for session-bound MFA codes.
ALTER TABLE auth_email_challenges
    ADD COLUMN web_session_id UUID NULL REFERENCES web_sessions(id) ON DELETE SET NULL;
