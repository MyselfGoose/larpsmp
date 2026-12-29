-- Day 5 finale: session lifecycle, body snapshots, participants, runtime singleton.
-- Objective logic (capture stages, egg escape) lands in later additive migrations.

CREATE TABLE finale_sessions (
    session_id                      UUID PRIMARY KEY,
    phase                           TEXT NOT NULL,
    stage                           INT NOT NULL DEFAULT 1,
    paused                          BOOLEAN NOT NULL DEFAULT FALSE,
    intermission_deadline           TIMESTAMPTZ NULL,
    intermission_remaining_millis   BIGINT NULL,
    created_at                      TIMESTAMPTZ NOT NULL,
    updated_at                      TIMESTAMPTZ NOT NULL,
    ended_at                        TIMESTAMPTZ NULL
);

CREATE TABLE finale_participants (
    session_id              UUID NOT NULL REFERENCES finale_sessions(session_id) ON DELETE CASCADE,
    account_id              UUID NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    state                   TEXT NOT NULL DEFAULT 'ACTIVE',
    joined_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (session_id, account_id)
);

CREATE TABLE finale_body_snapshots (
    session_id              UUID NOT NULL REFERENCES finale_sessions(session_id) ON DELETE CASCADE,
    account_id              UUID NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    world_name              TEXT NOT NULL,
    x                       DOUBLE PRECISION NOT NULL,
    y                       DOUBLE PRECISION NOT NULL,
    z                       DOUBLE PRECISION NOT NULL,
    yaw                     REAL NOT NULL,
    pitch                   REAL NOT NULL,
    inventory_data          BYTEA NOT NULL,
    armor_data              BYTEA NOT NULL,
    offhand_data            BYTEA NOT NULL,
    ender_chest_data        BYTEA NOT NULL,
    health                  DOUBLE PRECISION NOT NULL,
    food_level              INT NOT NULL,
    saturation              REAL NOT NULL,
    exhaustion              REAL NOT NULL,
    level                   INT NOT NULL,
    total_experience        INT NOT NULL,
    exp                     REAL NOT NULL,
    game_mode               TEXT NOT NULL,
    potion_effects_data     BYTEA NOT NULL,
    PRIMARY KEY (session_id, account_id)
);

CREATE TABLE finale_runtime (
    singleton_key           TEXT PRIMARY KEY,
    active_session_id       UUID NULL REFERENCES finale_sessions(session_id) ON DELETE SET NULL,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO finale_runtime (singleton_key, active_session_id, updated_at)
VALUES ('default', NULL, NOW());
