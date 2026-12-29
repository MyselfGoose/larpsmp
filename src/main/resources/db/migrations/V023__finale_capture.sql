-- FN-C: finale capture-stage progress on the session row (one point active at a time).
-- Additive: all columns are nullable / defaulted, so existing finale_sessions rows upgrade cleanly.

ALTER TABLE finale_sessions ADD COLUMN IF NOT EXISTS capture_point_index INT NOT NULL DEFAULT -1;
ALTER TABLE finale_sessions ADD COLUMN IF NOT EXISTS capture_owner UUID NULL;
ALTER TABLE finale_sessions ADD COLUMN IF NOT EXISTS capture_progress_millis BIGINT NOT NULL DEFAULT 0;
ALTER TABLE finale_sessions ADD COLUMN IF NOT EXISTS capture_thresholds TEXT NOT NULL DEFAULT '';
ALTER TABLE finale_sessions ADD COLUMN IF NOT EXISTS capture_pending BOOLEAN NOT NULL DEFAULT FALSE;
