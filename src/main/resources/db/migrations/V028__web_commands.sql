-- LarpSMP 2.0, Phase 3: durable command queue, unified audit, plugin heartbeat, intel reveals.
--
-- The web inserts typed commands; the plugin claims and executes them against the
-- authoritative in-memory game state. Money commands use economy_settlements for
-- idempotency. All other commands become OUTCOME_UNKNOWN on a lost lease.
--
-- Back up the database before applying this migration.

-- Durable command queue: web → plugin.
CREATE TABLE web_commands (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    idempotency_key         TEXT NOT NULL,
    type                    TEXT NOT NULL,
    version                 INT NOT NULL DEFAULT 1,
    payload                 JSONB NOT NULL DEFAULT '{}'::jsonb,
    payload_hash            TEXT NOT NULL,
    secret_payload          JSONB NULL,
    session_proof           TEXT NULL,
    actor_account_id        UUID NOT NULL REFERENCES accounts(id),
    actor_session_id        UUID NOT NULL REFERENCES web_sessions(id),
    reason                  TEXT NULL,
    preconditions           JSONB NULL,
    requested_ttl_seconds   INT NULL,
    submitted_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    cancel_requested_at     TIMESTAMPTZ NULL,
    status                  TEXT NOT NULL DEFAULT 'PENDING',
    claimed_by              TEXT NULL,
    claimed_at              TIMESTAMPTZ NULL,
    lease_until             TIMESTAMPTZ NULL,
    dispatched_at           TIMESTAMPTZ NULL,
    finished_at             TIMESTAMPTZ NULL,
    result                  JSONB NULL,
    error_code              TEXT NULL,
    error_detail            TEXT NULL,
    CONSTRAINT web_commands_status_check
        CHECK (status IN ('PENDING', 'PROCESSING', 'APPLIED', 'REJECTED', 'FAILED',
                          'EXPIRED', 'CANCELLED', 'OUTCOME_UNKNOWN', 'APPLIED_UNSAVED')),
    CONSTRAINT web_commands_idempotency_unique
        UNIQUE (actor_account_id, idempotency_key)
);

CREATE INDEX web_commands_pending_idx
    ON web_commands (submitted_at)
    WHERE status = 'PENDING';

CREATE INDEX web_commands_session_idx
    ON web_commands (actor_session_id, submitted_at DESC);

CREATE INDEX web_commands_account_status_idx
    ON web_commands (actor_account_id, status, submitted_at DESC);

-- Unified audit trail for all administrative actions (game and web).
CREATE TABLE admin_audit_events (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    occurred_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    origin              TEXT NOT NULL,
    actor_account_id    UUID NULL REFERENCES accounts(id),
    actor_label         TEXT NOT NULL,
    action              TEXT NOT NULL,
    target_kind         TEXT NULL,
    target_id           TEXT NULL,
    reason              TEXT NULL,
    before_state        JSONB NULL,
    after_state         JSONB NULL,
    outcome             TEXT NULL,
    command_id          UUID NULL REFERENCES web_commands(id),
    CONSTRAINT admin_audit_events_origin_check
        CHECK (origin IN ('GAME', 'WEB', 'CONSOLE', 'SYSTEM'))
);

CREATE INDEX admin_audit_events_time_idx
    ON admin_audit_events (occurred_at DESC);

CREATE INDEX admin_audit_events_actor_idx
    ON admin_audit_events (actor_account_id, occurred_at DESC)
    WHERE actor_account_id IS NOT NULL;

CREATE INDEX admin_audit_events_command_idx
    ON admin_audit_events (command_id)
    WHERE command_id IS NOT NULL;

-- Plugin heartbeat: a singleton row updated every few seconds.
CREATE TABLE plugin_heartbeat (
    id                  INT PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    instance_id         TEXT NOT NULL,
    started_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    beat_at             TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    plugin_version      TEXT NULL,
    protocol_version    INT NOT NULL DEFAULT 1,
    supported_commands  JSONB NOT NULL DEFAULT '{}'::jsonb,
    tps                 REAL NULL,
    online_count        INT NOT NULL DEFAULT 0,
    processor_state     TEXT NOT NULL DEFAULT 'starting',
    queue_depth         INT NOT NULL DEFAULT 0,
    warnings            JSONB NOT NULL DEFAULT '[]'::jsonb,
    runtime             JSONB NOT NULL DEFAULT '{}'::jsonb,
    CONSTRAINT plugin_heartbeat_processor_state_check
        CHECK (processor_state IN ('starting', 'running', 'standby', 'stopping', 'stopped'))
);

-- Intel break-glass reveals for competitor-admins.
CREATE TABLE intel_reveals (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id          UUID NOT NULL REFERENCES accounts(id),
    scope               TEXT NOT NULL,
    reason              TEXT NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at          TIMESTAMPTZ NOT NULL,
    command_id          UUID NULL REFERENCES web_commands(id)
);

CREATE INDEX intel_reveals_active_idx
    ON intel_reveals (account_id, scope, expires_at DESC);

-- View for unified audit (combines new audit events with legacy economy_admin_audit).
CREATE OR REPLACE VIEW private_audit AS
SELECT id, occurred_at, origin, actor_account_id, actor_label, action,
       target_kind, target_id, reason, before_state, after_state, outcome, command_id
FROM admin_audit_events
ORDER BY occurred_at DESC;

-- View for safe account reads (no password hash).
CREATE OR REPLACE VIEW private_accounts AS
SELECT a.id, a.username, a.email_verified, a.created_at, a.updated_at, a.last_login_at,
       ap.competitor, ap.spectator,
       tm.team_id,
       t.display_name AS team_name,
       t.slug AS team_slug,
       t.captain_account_id = a.id AS is_captain
FROM accounts a
LEFT JOIN account_participation ap ON ap.account_id = a.id
LEFT JOIN team_memberships tm ON tm.account_id = a.id
LEFT JOIN teams t ON t.id = tm.team_id;
