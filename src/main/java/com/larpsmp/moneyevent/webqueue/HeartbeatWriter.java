package com.larpsmp.moneyevent.webqueue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sql.DataSource;

/**
 * Upserts the {@code plugin_heartbeat} singleton. {@link #beat} does JDBC and must run off the main
 * thread; the values it writes are captured on the main thread first ({@link Snapshot}).
 */
public final class HeartbeatWriter {

    /** Server state captured on the main thread. */
    public record Snapshot(float tps, int onlineCount, JsonObject runtime) {
    }

    private static final String UPSERT_SQL = """
            INSERT INTO plugin_heartbeat (id, instance_id, started_at, beat_at, plugin_version, protocol_version,
                                          supported_commands, tps, online_count, processor_state, queue_depth,
                                          warnings, runtime)
            VALUES (1, ?, now(), now(), ?, ?, ?::jsonb, ?, ?, ?, ?, ?::jsonb, ?::jsonb)
            ON CONFLICT (id) DO UPDATE SET
                started_at = CASE WHEN plugin_heartbeat.instance_id = EXCLUDED.instance_id
                                  THEN plugin_heartbeat.started_at ELSE now() END,
                instance_id = EXCLUDED.instance_id, beat_at = now(),
                plugin_version = EXCLUDED.plugin_version, protocol_version = EXCLUDED.protocol_version,
                supported_commands = EXCLUDED.supported_commands,
                tps = EXCLUDED.tps, online_count = EXCLUDED.online_count,
                processor_state = EXCLUDED.processor_state, queue_depth = EXCLUDED.queue_depth,
                warnings = EXCLUDED.warnings, runtime = EXCLUDED.runtime
            """;

    private final DataSource dataSource;
    private final String instanceId;
    private final String pluginVersion;
    private final int protocolVersion;
    private final String supportedCommandsJson;
    private final Logger logger;
    private volatile boolean lastBeatFailed;

    public HeartbeatWriter(DataSource dataSource, String pluginVersion, WebCommandCatalog catalog, Logger logger) {
        this.dataSource = dataSource;
        this.instanceId = UUID.randomUUID().toString().substring(0, 8);
        this.pluginVersion = pluginVersion;
        this.protocolVersion = catalog.protocol();
        this.supportedCommandsJson = catalog.supportedCommandsJson().toString();
        this.logger = logger;
    }

    public String instanceId() {
        return instanceId;
    }

    public void beat(Snapshot snapshot, String processorState, int queueDepth, List<String> warnings) {
        JsonArray warningsJson = new JsonArray();
        warnings.forEach(warningsJson::add);
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(UPSERT_SQL)) {
            stmt.setString(1, instanceId);
            stmt.setString(2, pluginVersion);
            stmt.setInt(3, protocolVersion);
            stmt.setString(4, supportedCommandsJson);
            stmt.setFloat(5, snapshot.tps());
            stmt.setInt(6, snapshot.onlineCount());
            stmt.setString(7, processorState);
            stmt.setInt(8, Math.max(0, queueDepth));
            stmt.setString(9, warningsJson.toString());
            stmt.setString(10, snapshot.runtime().toString());
            stmt.executeUpdate();
            if (lastBeatFailed) {
                logger.info("Heartbeat writes recovered.");
            }
            lastBeatFailed = false;
        } catch (SQLException e) {
            if (!lastBeatFailed) {
                logger.log(Level.WARNING, "Heartbeat write failed", e);
            }
            lastBeatFailed = true;
        }
    }

    /** Mark the processor stopped on a clean shutdown so the site shows "offline" immediately. */
    public void markStopped() {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "UPDATE plugin_heartbeat SET processor_state = 'stopped', beat_at = now() WHERE id = 1 AND instance_id = ?")) {
            stmt.setString(1, instanceId);
            stmt.executeUpdate();
        } catch (SQLException e) {
            logger.log(Level.FINE, "Heartbeat stop mark failed", e);
        }
    }
}
