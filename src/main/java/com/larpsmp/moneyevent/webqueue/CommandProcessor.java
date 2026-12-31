package com.larpsmp.moneyevent.webqueue;

import com.larpsmp.moneyevent.admin.AdminOperations;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;

/**
 * Async command processor: owns a dedicated JDBC connection (not from the pool),
 * holds a session-level advisory lock, listens for NOTIFY events, and processes
 * web commands one at a time.
 *
 * <p>The processor runs entirely off the main thread. When it needs to execute
 * game-state changes, it schedules them on the main thread via the provided
 * {@link MainThreadExecutor} callback.
 */
public final class CommandProcessor implements Runnable {

    private static final long ADVISORY_LOCK_KEY = 0x4C41525053_4D50L; // "LARPSMP" in hex
    private static final int POLL_TIMEOUT_MS = 1000;
    private static final int LEASE_SECONDS = 30;
    private static final int RECONNECT_DELAY_MS = 5000;

    private final String jdbcUrl;
    private final DataSource asyncPool;
    private final HeartbeatWriter heartbeat;
    private final Logger logger;
    private final AtomicBoolean running = new AtomicBoolean(true);
    private volatile String state = "starting";
    private volatile AdminOperations adminOps;

    public interface MainThreadExecutor {
        void runOnMain(Runnable task);
    }

    private final MainThreadExecutor mainThread;

    public CommandProcessor(String jdbcUrl, DataSource asyncPool,
                            HeartbeatWriter heartbeat, MainThreadExecutor mainThread,
                            Logger logger) {
        this.jdbcUrl = jdbcUrl;
        this.asyncPool = asyncPool;
        this.heartbeat = heartbeat;
        this.mainThread = mainThread;
        this.logger = logger;
    }

    public void setAdminOperations(AdminOperations adminOps) {
        this.adminOps = adminOps;
    }

    public void shutdown() {
        running.set(false);
    }

    public String state() {
        return state;
    }

    @Override
    public void run() {
        while (running.get()) {
            try {
                runProcessorLoop();
            } catch (Exception e) {
                if (running.get()) {
                    logger.log(Level.SEVERE, "Command processor crashed, reconnecting in "
                            + RECONNECT_DELAY_MS + "ms", e);
                    state = "reconnecting";
                    sleep(RECONNECT_DELAY_MS);
                }
            }
        }
        state = "stopped";
    }

    private void runProcessorLoop() throws SQLException {
        try (Connection conn = DriverManager.getConnection(jdbcUrl)) {
            conn.setAutoCommit(true);

            // Acquire advisory lock
            try (PreparedStatement stmt = conn.prepareStatement(
                    "SELECT pg_try_advisory_lock(?)")) {
                stmt.setLong(1, ADVISORY_LOCK_KEY);
                ResultSet rs = stmt.executeQuery();
                if (!rs.next() || !rs.getBoolean(1)) {
                    state = "standby";
                    logger.info("Command processor: advisory lock held by another instance, standby");
                    sleep(POLL_TIMEOUT_MS * 5);
                    return;
                }
            }

            // LISTEN for notifications
            try (PreparedStatement stmt = conn.prepareStatement("LISTEN larp_commands")) {
                stmt.execute();
            }

            state = "running";
            logger.info("Command processor started (instance " + heartbeat.instanceId() + ")");

            // Recover: handle leftover PROCESSING rows from a crash
            recoverProcessingRows();

            while (running.get()) {
                // Expire overdue and handle cancellations
                expireAndCancel();

                // Claim and process one command
                boolean processed = claimAndProcess(conn);

                if (!processed) {
                    // Wait for NOTIFY or timeout (1s poll fallback)
                    PGConnection pgConn = conn.unwrap(PGConnection.class);
                    PGNotification[] notifications = pgConn.getNotifications(POLL_TIMEOUT_MS);
                    // notifications consumed; loop will try to claim again
                }
            }
        }
    }

    private void expireAndCancel() {
        try (Connection conn = asyncPool.getConnection()) {
            // Expire overdue PENDING commands
            try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE web_commands SET status = 'EXPIRED', finished_at = NOW() "
                    + "WHERE status = 'PENDING' AND submitted_at + "
                    + "COALESCE(requested_ttl_seconds * INTERVAL '1 second', INTERVAL '5 minutes') < NOW()")) {
                stmt.executeUpdate();
            }

            // Cancel requested
            try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE web_commands SET status = 'CANCELLED', finished_at = NOW() "
                    + "WHERE status = 'PENDING' AND cancel_requested_at IS NOT NULL")) {
                stmt.executeUpdate();
            }

            // Clear expired secret_payload from terminal rows
            try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE web_commands SET secret_payload = NULL "
                    + "WHERE secret_payload IS NOT NULL AND status NOT IN ('PENDING', 'PROCESSING')")) {
                stmt.executeUpdate();
            }
        } catch (SQLException e) {
            logger.log(Level.WARNING, "Expire/cancel sweep failed", e);
        }
    }

    private boolean claimAndProcess(Connection listenConn) {
        try (Connection conn = asyncPool.getConnection()) {
            conn.setAutoCommit(false);

            // Claim one PENDING command
            String claimSql = "UPDATE web_commands SET status = 'PROCESSING', "
                    + "claimed_by = ?, claimed_at = NOW(), "
                    + "lease_until = NOW() + INTERVAL '" + LEASE_SECONDS + " seconds' "
                    + "WHERE id = ("
                    + "  SELECT id FROM web_commands WHERE status = 'PENDING' "
                    + "  ORDER BY submitted_at FOR UPDATE SKIP LOCKED LIMIT 1"
                    + ") RETURNING *";

            try (PreparedStatement stmt = conn.prepareStatement(claimSql)) {
                stmt.setString(1, heartbeat.instanceId());
                ResultSet rs = stmt.executeQuery();
                if (!rs.next()) {
                    conn.rollback();
                    return false;
                }

                UUID commandId = UUID.fromString(rs.getString("id"));
                String type = rs.getString("type");
                UUID actorAccountId = UUID.fromString(rs.getString("actor_account_id"));
                UUID actorSessionId = UUID.fromString(rs.getString("actor_session_id"));
                String reason = rs.getString("reason");
                String payloadJson = rs.getString("payload");
                conn.commit();

                processCommand(commandId, type, actorAccountId, actorSessionId, reason, payloadJson);
                return true;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            logger.log(Level.WARNING, "Claim failed", e);
            return false;
        }
    }

    private void processCommand(UUID commandId, String type, UUID actorAccountId,
                                UUID actorSessionId, String reason, String payloadJson) {
        try {
            markDispatched(commandId);

            AdminOperations ops = this.adminOps;
            if (ops == null) {
                finishCommand(commandId, "REJECTED", "not_ready",
                        "Plugin is still starting, try again shortly", null);
                return;
            }

            switch (type) {
                case "money.give", "money.take", "money.set" -> {
                    processMoneyCommand(commandId, type, actorAccountId, reason, payloadJson, ops);
                }
                default -> {
                    finishCommand(commandId, "REJECTED", "unsupported_command",
                            "Command type '" + type + "' is not supported", null);
                }
            }
        } catch (Exception e) {
            logger.log(Level.SEVERE, "Command processing failed for " + commandId, e);
            try {
                finishCommand(commandId, "FAILED", "internal_error", e.getMessage(), null);
            } catch (SQLException finishError) {
                logger.log(Level.SEVERE, "Failed to write failure result for " + commandId, finishError);
            }
        }
    }

    private void processMoneyCommand(UUID commandId, String type, UUID actorAccountId,
                                     String reason, String payloadJson, AdminOperations ops) throws SQLException {
        // Parse payload: {"targetAccountId": "...", "amount": 123}
        // Minimal JSON parsing: extract targetAccountId and amount.
        UUID targetAccountId;
        long amount;
        String actorUsername;
        try {
            var payload = parseSimpleJson(payloadJson);
            String targetStr = payload.getOrDefault("targetAccountId", "");
            String amountStr = payload.getOrDefault("amount", "0");
            actorUsername = payload.getOrDefault("actorUsername", "unknown");
            targetAccountId = UUID.fromString(targetStr);
            amount = Long.parseLong(amountStr);
        } catch (Exception e) {
            finishCommand(commandId, "REJECTED", "invalid_payload",
                    "Bad payload: " + e.getMessage(), null);
            return;
        }

        if (amount < 0 && !"money.set".equals(type)) {
            finishCommand(commandId, "REJECTED", "invalid_payload",
                    "Amount must be non-negative", null);
            return;
        }

        if (reason == null || reason.isBlank()) {
            finishCommand(commandId, "REJECTED", "invalid_payload",
                    "A reason is required for money operations", null);
            return;
        }

        String settlementKey = commandId.toString();

        CompletableFuture<AdminOperations.MoneyResult> future = new CompletableFuture<>();
        mainThread.runOnMain(() -> {
            try {
                String action = type.substring("money.".length());
                AdminOperations.MoneyResult result = switch (action) {
                    case "give" -> ops.give(targetAccountId, amount, reason, actorAccountId, actorUsername, settlementKey);
                    case "take" -> ops.take(targetAccountId, amount, reason, actorAccountId, actorUsername, settlementKey);
                    case "set" -> ops.set(targetAccountId, amount, reason, actorAccountId, actorUsername, settlementKey);
                    default -> AdminOperations.MoneyResult.rejected("unsupported", "Unknown money action");
                };
                future.complete(result);
            } catch (Exception e) {
                future.completeExceptionally(e);
            }
        });

        try {
            AdminOperations.MoneyResult result = future.get(25, java.util.concurrent.TimeUnit.SECONDS);
            if (result.success()) {
                String resultJson = "{\"transactionId\":\"" + result.transactionId()
                        + "\",\"balanceBefore\":" + result.balanceBefore()
                        + ",\"balanceAfter\":" + result.balanceAfter() + "}";
                finishCommand(commandId, "APPLIED", null, null, resultJson);
            } else {
                finishCommand(commandId, "REJECTED", result.code(), result.message(), null);
            }
        } catch (java.util.concurrent.TimeoutException e) {
            logger.severe("Money command " + commandId + " timed out on main thread");
            finishCommand(commandId, "FAILED", "timeout",
                    "Command execution timed out", null);
        } catch (Exception e) {
            logger.log(Level.SEVERE, "Money command " + commandId + " failed", e);
            finishCommand(commandId, "FAILED", "internal_error", e.getMessage(), null);
        }
    }

    private static java.util.Map<String, String> parseSimpleJson(String json) {
        java.util.Map<String, String> map = new java.util.HashMap<>();
        if (json == null || json.isBlank()) return map;
        // Strip outer braces and split on commas (simple flat-object parser)
        String inner = json.trim();
        if (inner.startsWith("{")) inner = inner.substring(1);
        if (inner.endsWith("}")) inner = inner.substring(0, inner.length() - 1);
        for (String pair : inner.split(",")) {
            String[] kv = pair.split(":", 2);
            if (kv.length == 2) {
                String key = kv[0].trim().replaceAll("^\"|\"$", "");
                String value = kv[1].trim().replaceAll("^\"|\"$", "");
                map.put(key, value);
            }
        }
        return map;
    }

    private void markDispatched(UUID commandId) throws SQLException {
        try (Connection conn = asyncPool.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "UPDATE web_commands SET dispatched_at = NOW() WHERE id = ?")) {
            stmt.setObject(1, commandId);
            stmt.executeUpdate();
        }
    }

    private void finishCommand(UUID commandId, String status, String errorCode,
                               String errorDetail, String resultJson) throws SQLException {
        try (Connection conn = asyncPool.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "UPDATE web_commands SET status = ?, finished_at = NOW(), "
                     + "error_code = ?, error_detail = ?, "
                     + "result = ?::jsonb, secret_payload = NULL, session_proof = NULL "
                     + "WHERE id = ? AND claimed_by = ?")) {
            stmt.setString(1, status);
            stmt.setString(2, errorCode);
            stmt.setString(3, errorDetail);
            stmt.setString(4, resultJson);
            stmt.setObject(5, commandId);
            stmt.setString(6, heartbeat.instanceId());
            int updated = stmt.executeUpdate();
            if (updated == 0) {
                logger.warning("Fencing: command " + commandId + " no longer owned by this instance");
            }
        }
    }

    private void recoverProcessingRows() {
        try (Connection conn = asyncPool.getConnection()) {
            // Rows with dispatched_at NULL were never handed to main → back to PENDING if not expired
            try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE web_commands SET status = 'PENDING', claimed_by = NULL, "
                    + "claimed_at = NULL, lease_until = NULL "
                    + "WHERE status = 'PROCESSING' AND dispatched_at IS NULL "
                    + "AND submitted_at + COALESCE(requested_ttl_seconds * INTERVAL '1 second', "
                    + "INTERVAL '5 minutes') > NOW()")) {
                int recovered = stmt.executeUpdate();
                if (recovered > 0) {
                    logger.info("Recovered " + recovered + " undispatched commands to PENDING");
                }
            }

            // Rows with dispatched_at set → OUTCOME_UNKNOWN (they may have run)
            try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE web_commands SET status = 'OUTCOME_UNKNOWN', finished_at = NOW() "
                    + "WHERE status = 'PROCESSING' AND dispatched_at IS NOT NULL")) {
                int unknown = stmt.executeUpdate();
                if (unknown > 0) {
                    logger.warning(unknown + " commands set to OUTCOME_UNKNOWN after crash recovery");
                }
            }

            // Expire rows that passed their TTL while we were down
            try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE web_commands SET status = 'EXPIRED', finished_at = NOW() "
                    + "WHERE status = 'PENDING' AND submitted_at + "
                    + "COALESCE(requested_ttl_seconds * INTERVAL '1 second', INTERVAL '5 minutes') < NOW()")) {
                stmt.executeUpdate();
            }
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Recovery sweep failed", e);
        }
    }

    private void sleep(int ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
