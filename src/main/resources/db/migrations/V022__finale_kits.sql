-- FN-B: finale per-life kit storage and per-participant current life id.
-- Additive: no existing rows need backfill (current_life_id stays NULL until a life is minted).

ALTER TABLE finale_participants ADD COLUMN IF NOT EXISTS current_life_id UUID NULL;

CREATE TABLE IF NOT EXISTS finale_kits (
    kit_id          TEXT PRIMARY KEY,
    inventory_data  BYTEA NOT NULL,
    armor_data      BYTEA NOT NULL,
    offhand_data    BYTEA NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL
);
