-- WEB-H: public, secret-free live view of the active finale for the website.
-- Exposes only broadcast-safe fields (phase, timers, capture point/owner/percent, egg carrier
-- username + delivered count, spectator usernames). No inventories, snapshots, emails, hashes or
-- account ids. Zero rows when no finale is live (finale_runtime.active_session_id IS NULL).
--
-- capture_percent uses the default scaled reference window (fullCaptureMillis(1) with
-- finale.capture-speed-multiplier = 3 => 200000 ms); it is a display approximation for the bar and
-- is clamped to 0..100. The exact live percent is the plugin's boss bar.

CREATE VIEW public_finale_live AS
SELECT s.session_id                                      AS session_id,
       s.phase                                           AS phase,
       s.stage                                           AS stage,
       s.paused                                          AS paused,
       s.created_at                                      AS started_at,
       s.intermission_deadline                           AS intermission_deadline,
       CASE WHEN s.phase IN ('STAGE_ONE', 'STAGE_TWO') AND s.capture_point_index >= 0
            THEN s.capture_point_index + 1 END           AS capture_point,
       ct.slug                                           AS capture_team_slug,
       ct.display_name                                   AS capture_team_name,
       ct.color                                          AS capture_team_color,
       CASE WHEN s.phase IN ('STAGE_ONE', 'STAGE_TWO') AND s.capture_point_index >= 0
            THEN LEAST(100, GREATEST(0,
                 ROUND(s.capture_progress_millis * 100.0 / 200000)))::int END
                                                         AS capture_percent,
       CASE WHEN s.phase = 'EGG_ESCAPE' THEN s.egg_index END
                                                         AS egg_index,
       s.egg_state                                       AS egg_state,
       s.egg_delivered_count                             AS egg_delivered_count,
       ca.username                                       AS egg_carrier_username,
       s.egg_carry_deadline                              AS egg_carry_deadline,
       COALESCE(spec.usernames, ARRAY[]::text[])         AS spectator_usernames
FROM finale_runtime r
JOIN finale_sessions s ON s.session_id = r.active_session_id
LEFT JOIN teams ct ON ct.id = s.capture_owner
LEFT JOIN accounts ca ON ca.id = s.egg_carrier
LEFT JOIN LATERAL (
    SELECT array_agg(a.username ORDER BY a.username) AS usernames
    FROM finale_participants p
    JOIN accounts a ON a.id = p.account_id
    WHERE p.session_id = s.session_id AND p.state = 'SPECTATING_FINALE'
) spec ON TRUE;
-- SELECT is granted to larpsmp_public_reader by scripts/create-public-reader.sh (not here: the
-- role may not exist when migrations run, e.g. in CI/test databases).
