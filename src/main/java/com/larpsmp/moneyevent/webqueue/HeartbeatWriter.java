package com.larpsmp.moneyevent.webqueue;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sql.DataSource;

/**
 * Writes the plugin heartbeat singleton row every few seconds.
 * The row is upserted so the first write creates it.
 */
public final class HeartbeatWriter {

    private static final String UPSERT_SQL =
            "INSERT INTO plugin_heartbeat (id, instance_id, beat_at, plugin_version, protocol_version, "
            + "tps, online_count, processor_state, queue_depth, warnings, runtime) "
            + "VALUES (1, ?, NOW(), ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb) "
            + "ON CONFLICT (id) DO UPDATE SET "
            + "instance_id = EXCLUDED.instance_id, beat_at = NOW(), "
            + "plugin_version = EXCLUDED.plugin_version, protocol_version = EXCLUDED.protocol_version, "
            + "tps = EXCLUDED.tps, online_count = EXCLUDED.online_count, "
            + "processor_state = EXCLUDED.processor_state, queue_depth = EXCLUDED.queue_depth, "
            + "warnings = EXCLUDED.warnings, runtime = EXCLUDED.runtime";

    private final DataSource dataSource;
    private final String instanceId;
    private final Logger logger;
    private String pluginVersion;
    private int protocolVersion = 1;

    public HeartbeatWriter(DataSource dataSource, Logger logger) {
        this.dataSource = dataSource;
        this.instanceId = UUID.randomUUID().toString().substring(0, 8);
        this.logger = logger;
    }

    public void setPluginVersion(String version) {
        this.pluginVersion = version;
    }

    public void setProtocolVersion(int version) {
        this.protocolVersion = version;
    }

    public String instanceId() {
        return instanceId;
    }

    /**
     * Write a heartbeat. Called from an async thread, never the main thread.
     */
    public void beat(float tps, int onlineCount, String processorState,
                     int queueDepth, String warningsJson, String runtimeJson) {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(UPSERT_SQL)) {
            stmt.setString(1, instanceId);
            stmt.setString(2, pluginVersion);
            stmt.setInt(3, protocolVersion);
            stmt.setFloat(4, tps);
            stmt.setInt(5, onlineCount);
            stmt.setString(6, processorState);
            stmt.setInt(7, queueDepth);
            stmt.setString(8, warningsJson != null ? warningsJson : "[]");
            stmt.setString(9, runtimeJson != null ? runtimeJson : "{}");
            stmt.executeUpdate();
        } catch (SQLException e) {
            logger.log(Level.WARNING, "Heartbeat write failed", e);
        }
    }
}
