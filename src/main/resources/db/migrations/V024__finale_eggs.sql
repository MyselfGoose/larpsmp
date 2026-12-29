-- FN-D: finale egg-escape state on the session row (one active egg at a time).
-- Additive: all columns nullable / defaulted so existing finale_sessions rows upgrade cleanly.

ALTER TABLE finale_sessions ADD COLUMN IF NOT EXISTS egg_index INT NOT NULL DEFAULT 0;
ALTER TABLE finale_sessions ADD COLUMN IF NOT EXISTS egg_state TEXT NOT NULL DEFAULT 'NONE';
ALTER TABLE finale_sessions ADD COLUMN IF NOT EXISTS egg_carrier UUID NULL;
ALTER TABLE finale_sessions ADD COLUMN IF NOT EXISTS egg_carry_deadline TIMESTAMPTZ NULL;
ALTER TABLE finale_sessions ADD COLUMN IF NOT EXISTS egg_delivered_count INT NOT NULL DEFAULT 0;
ALTER TABLE finale_sessions ADD COLUMN IF NOT EXISTS egg_reward_pending BOOLEAN NOT NULL DEFAULT FALSE;
