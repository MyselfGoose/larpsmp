-- V029: Competition lifecycle — snapshots, schedule, state and cutoff.
-- Back up the DB before running.

-- Standings snapshots: taken by the plugin every 5 min + on every payout.
CREATE TABLE IF NOT EXISTS standings_snapshots (
    id          BIGSERIAL PRIMARY KEY,
    taken_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    team_id     UUID NOT NULL REFERENCES teams(id),
    wealth      BIGINT NOT NULL,
    cause       TEXT NOT NULL DEFAULT 'periodic'
);
CREATE INDEX IF NOT EXISTS standings_snapshots_team_taken_idx
    ON standings_snapshots (team_id, taken_at);

-- Player balance snapshots (taken with standings snapshots).
CREATE TABLE IF NOT EXISTS player_balance_snapshots (
    id          BIGSERIAL PRIMARY KEY,
    taken_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    account_id  UUID NOT NULL REFERENCES accounts(id),
    balance     BIGINT NOT NULL
);
CREATE INDEX IF NOT EXISTS player_balance_snapshots_account_taken_idx
    ON player_balance_snapshots (account_id, taken_at);

-- Competition schedule (admin-entered, informational).
CREATE TABLE IF NOT EXISTS competition_schedule (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    kind        TEXT NOT NULL,
    label       TEXT NOT NULL,
    starts_at   TIMESTAMPTZ,
    ends_at     TIMESTAMPTZ,
    notes       TEXT DEFAULT '',
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Competition state singleton.
CREATE TABLE IF NOT EXISTS competition_state (
    id                      INT PRIMARY KEY CHECK (id = 1) DEFAULT 1,
    timezone                TEXT NOT NULL DEFAULT 'Europe/London',
    final_cutoff_at         TIMESTAMPTZ,
    frozen_at               TIMESTAMPTZ,
    results_published_at    TIMESTAMPTZ,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Insert the singleton if it doesn't exist.
INSERT INTO competition_state (id) VALUES (1) ON CONFLICT DO NOTHING;

-- Competition results: versioned, immutable per version.
CREATE TABLE IF NOT EXISTS competition_results (
    version         INT NOT NULL,
    team_id         UUID NOT NULL REFERENCES teams(id),
    rank            INT NOT NULL,
    wealth          BIGINT NOT NULL,
    tied            BOOLEAN NOT NULL DEFAULT false,
    tiebreak_note   TEXT,
    recorded_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    recorded_by     UUID REFERENCES accounts(id),
    reason          TEXT,
    reveal_hidden   BOOLEAN NOT NULL DEFAULT false,
    PRIMARY KEY (version, team_id)
);
