-- Each capture point can be completed more than once per day (config: capture.captures-per-day).

ALTER TABLE capture_day_completions DROP CONSTRAINT capture_day_completions_pkey;
ALTER TABLE capture_day_completions ADD PRIMARY KEY (capture_id);

CREATE INDEX capture_day_completions_day_idx ON capture_day_completions (day_key, point_id);
