package com.larpsmp.moneyevent.webqueue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.larpsmp.moneyevent.webqueue.WebCommandCatalog.CommandSpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.jetbrains.annotations.Nullable;
import org.postgresql.PGConnection;

/**
 * Claims web commands from {@code web_commands} and executes them through the plugin's own services.
 *
 * <p>One async thread. It owns a dedicated JDBC connection (not from the pool) that holds a session
 * advisory lock (so only one processor runs against a database) and LISTENs on {@code larp_commands};
 * {@code getNotifications(1000)} doubles as the 1 s fallback poll. Commands run one at a time in
 * submission order. Every check that needs the database runs here, off the main thread; only the
 * service call itself is handed to the main thread.
 *
 * <p>Delivery: money commands are applied at most once (the {@code economy_settlements} key is
 * written in the same transaction as the ledger row, and recovery checks it). Every other command
 * is dispatched at most once: {@code dispatched_at} is committed before dispatch and a dispatched
 * row is never re-dispatched; after a crash it becomes {@code OUTCOME_UNKNOWN}.
 */
public final class WebCommandProcessor implements Runnable {

    static final long ADVISORY_LOCK_KEY = 0x4C4152_50534D50L;
    private static final int POLL_TIMEOUT_MS = 1000;
    private static final int LEASE_SECONDS = 30;
    private static final int RECONNECT_DELAY_MS = 5000;
    private static final int MAX_PAYLOAD_BYTES = 8192;
    static final Duration MFA_WINDOW = Duration.ofHours(12);
    static final Duration STEP_UP_WINDOW = Duration.ofMinutes(30);

    /** Result of one command. */
    public record Outcome(
            String status,
            @Nullable String errorCode,
            @Nullable String errorDetail,
            @Nullable JsonObject result,
            @Nullable JsonObject auditBefore,
            @Nullable JsonObject auditAfter,
            boolean audit
    ) {
        public static Outcome applied(JsonObject result) {
            return new Outcome("APPLIED", null, null, result, null, null, true);
        }

        public static Outcome rejected(String code, String detail) {
            return new Outcome("REJECTED", code, detail, null, null, null, true);
        }

        public static Outcome failed(String code, String detail) {
            return new Outcome("FAILED", code, detail, null, null, null, true);
        }

        public Outcome withAudit(@Nullable JsonObject before, @Nullable JsonObject after) {
            return new Outcome(status, errorCode, errorDetail, result, before, after, audit);
        }

        public Outcome withoutAudit() {
            return new Outcome(status, errorCode, errorDetail, result, auditBefore, auditAfter, false);
        }
    }

    /** The authorised actor of a claimed command. */
    public record Actor(
            UUID accountId,
            String username,
            UUID sessionId,
            boolean pluginAdmin,
            boolean serverOperator,
            @Nullable UUID captainTeamId,
            boolean elevated,
            boolean steppedUp
    ) {
        public WebActorSource source() {
            return new WebActorSource(accountId, username, pluginAdmin, serverOperator);
        }
    }

    /** A claimed command (secret and proof were removed from the row in the claim UPDATE). */
    public record Claimed(
            UUID id,
            String type,
            int version,
            String payloadJson,
            @Nullable String secretJson,
            @Nullable String sessionProof,
            UUID actorAccountId,
            UUID actorSessionId,
            @Nullable String reason,
            @Nullable String preconditionsJson,
            @Nullable Integer requestedTtlSeconds,
            Instant submittedAt,
            Instant claimedAtDb
    ) {
    }

    /** Executes a validated, authorised command. Implementations decide which thread they use. */
    public interface Executor {
        Outcome execute(Claimed command, CommandSpec spec, Map<String, Object> params,
                        @Nullable String reason, Actor actor, Dispatch dispatch) throws Exception;
    }

    /**
     * Hand-off to the main thread. {@link #onMain} re-checks the deadline immediately before
     * running and returns {@code null} (meaning EXPIRED, not run) when it has passed.
     */
    public interface Dispatch {
        <T> @Nullable T onMain(java.util.function.Supplier<T> task) throws Exception;
    }

    public interface MainThread {
        void run(Runnable task);
    }

    /** Connection settings for the dedicated LISTEN connection. */
    public record ListenConfig(String jdbcUrl, @Nullable String user, @Nullable String password) {
    }

    private final ListenConfig listenConfig;
    private final DataSource pool;
    private final WebCommandCatalog catalog;
    private final Executor executor;
    private final MainThread mainThread;
    private final String instanceId;
    private final Logger logger;
    private final com.larpsmp.moneyevent.policy.PolicyService policy;
    private final AdminPolicyGuard policyGuard;
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final AtomicInteger processed = new AtomicInteger();
    private volatile String state = "starting";
    private volatile @Nullable String lastError;
    private volatile Consumer<String> changeListener = topic -> { };

    public WebCommandProcessor(ListenConfig listenConfig, DataSource pool, WebCommandCatalog catalog,
                               Executor executor, MainThread mainThread, String instanceId, Logger logger) {
        this(listenConfig, pool, catalog, executor, mainThread, instanceId, logger,
                com.larpsmp.moneyevent.policy.PolicyService.defaults());
    }

    public WebCommandProcessor(ListenConfig listenConfig, DataSource pool, WebCommandCatalog catalog,
                               Executor executor, MainThread mainThread, String instanceId, Logger logger,
                               com.larpsmp.moneyevent.policy.PolicyService policy) {
        this.listenConfig = listenConfig;
        this.pool = pool;
        this.catalog = catalog;
        this.executor = executor;
        this.mainThread = mainThread;
        this.instanceId = instanceId;
        this.logger = logger;
        this.policy = policy;
        this.policyGuard = new AdminPolicyGuard(policy);
    }

    public void setChangeListener(Consumer<String> listener) {
        this.changeListener = listener;
    }

    public void shutdown() {
        running.set(false);
    }

    public String state() {
        return state;
    }

    public @Nullable String lastError() {
        return lastError;
    }

    public int processedCount() {
        return processed.get();
    }

    @Override
    public void run() {
        while (running.get()) {
            try {
                loop();
            } catch (Exception exception) {
                if (running.get()) {
                    lastError = exception.getClass().getSimpleName() + ": " + exception.getMessage();
                    logger.log(Level.WARNING, "Web command processor lost its connection; retrying in "
                            + RECONNECT_DELAY_MS + " ms", exception);
                    state = "starting";
                    sleep(RECONNECT_DELAY_MS);
                }
            }
        }
        state = "stopped";
    }

    private Connection openListenConnection() throws SQLException {
        Properties props = new Properties();
        if (listenConfig.user() != null) {
            props.setProperty("user", listenConfig.user());
        }
        if (listenConfig.password() != null) {
            props.setProperty("password", listenConfig.password());
        }
        props.setProperty("ApplicationName", "larpsmp-command-processor");
        return DriverManager.getConnection(listenConfig.jdbcUrl(), props);
    }

    private void loop() throws SQLException {
        try (Connection listen = openListenConnection()) {
            listen.setAutoCommit(true);
            try (PreparedStatement stmt = listen.prepareStatement("SELECT pg_try_advisory_lock(?)")) {
                stmt.setLong(1, ADVISORY_LOCK_KEY);
                try (ResultSet rs = stmt.executeQuery()) {
                    if (!rs.next() || !rs.getBoolean(1)) {
                        if (!"standby".equals(state)) {
                            logger.warning("Web command processor: another instance holds the queue lock; standing by.");
                        }
                        state = "standby";
                        sleep(POLL_TIMEOUT_MS * 5);
                        return;
                    }
                }
            }
            try (PreparedStatement stmt = listen.prepareStatement("LISTEN larp_commands")) {
                stmt.execute();
            }
            state = "running";
            lastError = null;
            logger.info("Web command processor running (instance " + instanceId + ").");
            recover();
            PGConnection pg = listen.unwrap(PGConnection.class);
            while (running.get()) {
                sweep();
                if (!claimAndProcess()) {
                    pg.getNotifications(POLL_TIMEOUT_MS);
                }
                if (listen.isClosed()) {
                    throw new SQLException("listen connection closed");
                }
            }
        }
    }

    /** Expire overdue and cancelled PENDING rows; scrub secrets on every terminal row. */
    void sweep() {
        try (Connection conn = pool.getConnection()) {
            try (PreparedStatement stmt = conn.prepareStatement("""
                    UPDATE web_commands SET status = 'EXPIRED', finished_at = now(),
                           error_code = 'expired', error_detail = 'Not processed before its deadline',
                           secret_payload = NULL, session_proof = NULL
                    WHERE status = 'PENDING'
                      AND submitted_at + make_interval(secs => LEAST(COALESCE(requested_ttl_seconds, 300), 300)) < now()
                    """)) {
                stmt.executeUpdate();
            }
            try (PreparedStatement stmt = conn.prepareStatement("""
                    UPDATE web_commands SET status = 'CANCELLED', finished_at = now(),
                           secret_payload = NULL, session_proof = NULL
                    WHERE status = 'PENDING' AND cancel_requested_at IS NOT NULL
                    """)) {
                stmt.executeUpdate();
            }
            try (PreparedStatement stmt = conn.prepareStatement("""
                    UPDATE web_commands SET secret_payload = NULL, session_proof = NULL
                    WHERE (secret_payload IS NOT NULL OR session_proof IS NOT NULL)
                      AND status NOT IN ('PENDING', 'PROCESSING')
                    """)) {
                stmt.executeUpdate();
            }
        } catch (SQLException exception) {
            logger.log(Level.WARNING, "Web command sweep failed", exception);
        }
    }

    /**
     * Startup recovery for rows left PROCESSING by a crash or restart. Nothing is ever re-run:
     * the claim already cleared the session proof, so a re-queued row could only be refused later
     * with a misleading error.
     * Undispatched → EXPIRED (never ran, nothing changed). Dispatched money → reconciled from the
     * settlement. Any other dispatched row → OUTCOME_UNKNOWN.
     */
    void recover() {
        try (Connection conn = pool.getConnection()) {
            record Leftover(UUID id, String type, UUID actor, String actorLabel, String reason, String payload,
                            boolean dispatched) {
            }
            java.util.List<Leftover> leftovers = new java.util.ArrayList<>();
            try (PreparedStatement stmt = conn.prepareStatement("""
                    SELECT c.id, c.type, c.actor_account_id, a.username, c.reason, c.payload::text,
                           c.dispatched_at IS NOT NULL
                    FROM web_commands c LEFT JOIN accounts a ON a.id = c.actor_account_id
                    WHERE c.status = 'PROCESSING'
                    """);
                 ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    leftovers.add(new Leftover(rs.getObject(1, UUID.class), rs.getString(2),
                            rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6),
                            rs.getBoolean(7)));
                }
            }
            for (Leftover row : leftovers) {
                Outcome outcome;
                if (!row.dispatched()) {
                    outcome = new Outcome("EXPIRED", "interrupted_not_run",
                            "The server restarted before this ran. Nothing was changed; send it again if it is still needed.",
                            null, null, null, true);
                } else if (row.type().startsWith("money.")) {
                    outcome = reconcileMoney(conn, row.id());
                } else {
                    outcome = new Outcome("OUTCOME_UNKNOWN", "interrupted",
                            "The plugin stopped while this command was running. Check the live state before re-submitting.",
                            null, null, null, true);
                }
                finishRecovered(conn, row.id(), row.type(), row.actor(),
                        row.actorLabel() == null ? "unknown" : row.actorLabel(), row.reason(), row.payload(), outcome);
                logger.warning("Recovered web command " + row.id() + " (" + row.type() + ") as " + outcome.status());
            }
        } catch (SQLException exception) {
            logger.log(Level.SEVERE, "Web command recovery failed", exception);
        }
    }

    private Outcome reconcileMoney(Connection conn, UUID commandId) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(
                "SELECT parent_transaction_id FROM economy_settlements WHERE kind = 'ADMIN_CMD' AND external_id = ?")) {
            stmt.setString(1, commandId.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    JsonObject result = new JsonObject();
                    result.addProperty("transactionId", String.valueOf(rs.getObject(1)));
                    result.addProperty("recovered", true);
                    return Outcome.applied(result);
                }
            }
        }
        return Outcome.failed("interrupted_not_applied",
                "The plugin stopped before the money change was committed. Nothing was changed; it is safe to submit again.");
    }

    private void finishRecovered(Connection conn, UUID id, String type, UUID actor, String actorLabel,
                                 @Nullable String reason, String payloadJson, Outcome outcome) throws SQLException {
        conn.setAutoCommit(false);
        try {
            try (PreparedStatement stmt = conn.prepareStatement("""
                    UPDATE web_commands SET status = ?, finished_at = now(), error_code = ?, error_detail = ?,
                           result = ?::jsonb, secret_payload = NULL, session_proof = NULL
                    WHERE id = ? AND status = 'PROCESSING'
                    """)) {
                stmt.setString(1, outcome.status());
                stmt.setString(2, outcome.errorCode());
                stmt.setString(3, outcome.errorDetail());
                stmt.setString(4, outcome.result() == null ? null : outcome.result().toString());
                stmt.setObject(5, id);
                stmt.executeUpdate();
            }
            insertAudit(conn, id, type, actor, actorLabel, reason, payloadJson, outcome);
            conn.commit();
        } catch (SQLException exception) {
            conn.rollback();
            throw exception;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    /** Claim the oldest PENDING command and process it. Returns false when the queue is empty. */
    boolean claimAndProcess() {
        Claimed claimed;
        try {
            claimed = claim();
        } catch (SQLException exception) {
            logger.log(Level.WARNING, "Web command claim failed", exception);
            return false;
        }
        if (claimed == null) {
            return false;
        }
        Outcome outcome;
        try {
            outcome = process(claimed);
        } catch (Exception exception) {
            logger.log(Level.SEVERE, "Web command " + claimed.id() + " (" + claimed.type() + ") failed", exception);
            outcome = Outcome.failed("internal_error", "The plugin hit an internal error; nothing was reported as done.");
        }
        if (outcome != null) {
            finish(claimed, outcome);
        }
        processed.incrementAndGet();
        return true;
    }

    private @Nullable Claimed claim() throws SQLException {
        String sql = """
                WITH next AS (
                    SELECT id, session_proof, secret_payload FROM web_commands
                    WHERE status = 'PENDING' AND cancel_requested_at IS NULL
                    ORDER BY submitted_at
                    FOR UPDATE SKIP LOCKED
                    LIMIT 1
                )
                UPDATE web_commands c SET status = 'PROCESSING', claimed_by = ?, claimed_at = now(),
                       lease_until = now() + make_interval(secs => ?), session_proof = NULL, secret_payload = NULL
                FROM next WHERE c.id = next.id
                RETURNING c.id, c.type, c.version, c.payload::text, next.secret_payload::text, next.session_proof,
                          c.actor_account_id, c.actor_session_id, c.reason, c.preconditions::text,
                          c.requested_ttl_seconds, c.submitted_at, now()
                """;
        try (Connection conn = pool.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, instanceId);
            stmt.setInt(2, LEASE_SECONDS);
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Object ttl = rs.getObject(11);
                return new Claimed(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        rs.getInt(3),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getString(6),
                        rs.getObject(7, UUID.class),
                        rs.getObject(8, UUID.class),
                        rs.getString(9),
                        rs.getString(10),
                        ttl == null ? null : ((Number) ttl).intValue(),
                        rs.getTimestamp(12).toInstant(),
                        rs.getTimestamp(13).toInstant());
            }
        }
    }

    /** Validate, authorise and execute. Returns null when the row was left for recovery (shutdown). */
    @Nullable Outcome process(Claimed cmd) throws Exception {
        CommandSpec spec = catalog.find(cmd.type()).orElse(null);
        if (spec == null) {
            return Outcome.rejected("unsupported_command", "Command type '" + cmd.type() + "' is not supported by this plugin version.");
        }
        if (cmd.version() != 1) {
            return Outcome.rejected("unsupported_version", "Version " + cmd.version() + " of " + cmd.type() + " is not supported.");
        }
        if (cmd.payloadJson() != null && cmd.payloadJson().getBytes(StandardCharsets.UTF_8).length > MAX_PAYLOAD_BYTES) {
            return Outcome.rejected("payload_too_large", "The request is too large.");
        }
        // Deadline: submitted + min(requested, cap), measured from the DB clock at claim, then nanoTime.
        int ttl = Math.min(cmd.requestedTtlSeconds() == null ? spec.ttlSeconds() : cmd.requestedTtlSeconds(), spec.ttlSeconds());
        Instant deadline = cmd.submittedAt().plusSeconds(Math.max(1, ttl));
        long remainingNanos = Duration.between(cmd.claimedAtDb(), deadline).toNanos();
        if (remainingNanos <= 0) {
            return expiredOutcome();
        }
        long deadlineNanos = System.nanoTime() + remainingNanos;

        Map<String, Object> params;
        String reason;
        JsonObject secret;
        try {
            JsonObject payload = cmd.payloadJson() == null || cmd.payloadJson().isBlank()
                    ? new JsonObject() : JsonParser.parseString(cmd.payloadJson()).getAsJsonObject();
            params = WebCommandCatalog.validate(spec, payload);
            reason = WebCommandCatalog.validateReason(spec, cmd.reason());
            secret = cmd.secretJson() == null ? new JsonObject() : JsonParser.parseString(cmd.secretJson()).getAsJsonObject();
            for (String key : secret.keySet()) {
                if (!spec.secretFields().contains(key)) {
                    throw new WebCommandCatalog.InvalidPayloadException("Unexpected secret field");
                }
            }
        } catch (WebCommandCatalog.InvalidPayloadException exception) {
            return Outcome.rejected("invalid_payload", exception.getMessage());
        } catch (RuntimeException exception) {
            return Outcome.rejected("invalid_payload", "The request body is not valid JSON.");
        }

        AuthorizationResult auth = authorize(cmd, spec, params);
        if (auth.rejection() != null) {
            return auth.rejection();
        }
        Actor actor = auth.actor();

        if (exceededRateLimit(cmd.actorAccountId())) {
            return Outcome.rejected("rate_limited", "Too many commands from this account. Wait a few minutes.");
        }

        markDispatched(cmd.id());
        DispatchImpl dispatch = new DispatchImpl(deadlineNanos, cmd.id());
        Claimed withSecret = new Claimed(cmd.id(), cmd.type(), cmd.version(), cmd.payloadJson(),
                secret.toString(), null, cmd.actorAccountId(), cmd.actorSessionId(), reason,
                cmd.preconditionsJson(), cmd.requestedTtlSeconds(), cmd.submittedAt(), cmd.claimedAtDb());
        try {
            Outcome outcome = executor.execute(withSecret, spec, params, reason, actor, dispatch);
            if (dispatch.expired) {
                return expiredOutcome();
            }
            return outcome;
        } catch (ShutdownDuringDispatch exception) {
            logger.warning("Plugin stopping while web command " + cmd.id() + " was on the main thread; "
                    + "it will be recovered on the next start.");
            return null;
        }
    }

    private static Outcome expiredOutcome() {
        return new Outcome("EXPIRED", "expired", "Not processed before its deadline; nothing was changed.",
                null, null, null, false);
    }

    record AuthorizationResult(@Nullable Actor actor, @Nullable Outcome rejection) {
    }

    /** Re-authorise the actor against the live tables, off the main thread. */
    AuthorizationResult authorize(Claimed cmd, CommandSpec spec, Map<String, Object> params) throws SQLException {
        String sql = """
                SELECT s.account_id, s.revoked_at, s.idle_expires_at, s.absolute_expires_at, s.command_verifier,
                       s.mfa_verified_at, s.step_up_at, now() AS db_now, a.username,
                       EXISTS (SELECT 1 FROM account_plugin_admins p WHERE p.account_id = a.id) AS plugin_admin,
                       EXISTS (SELECT 1 FROM account_server_operators o WHERE o.account_id = a.id) AS server_op,
                       (SELECT t.id FROM teams t WHERE t.captain_account_id = a.id AND t.archived_at IS NULL
                        ORDER BY t.sort_order LIMIT 1) AS captain_team
                FROM web_sessions s JOIN accounts a ON a.id = s.account_id
                WHERE s.id = ?
                """;
        try (Connection conn = pool.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setObject(1, cmd.actorSessionId());
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return reject("bad_session", "Your web session no longer exists. Sign in again.");
                }
                UUID sessionAccount = rs.getObject("account_id", UUID.class);
                if (!sessionAccount.equals(cmd.actorAccountId())) {
                    return reject("bad_session", "The session does not belong to the submitting account.");
                }
                Instant now = rs.getTimestamp("db_now").toInstant();
                if (rs.getTimestamp("revoked_at") != null
                        || !now.isBefore(rs.getTimestamp("idle_expires_at").toInstant())
                        || !now.isBefore(rs.getTimestamp("absolute_expires_at").toInstant())) {
                    return reject("bad_session", "Your web session has ended. Sign in again.");
                }
                String verifier = rs.getString("command_verifier");
                if (verifier == null || cmd.sessionProof() == null
                        || !constantTimeEquals(sha256Hex(cmd.sessionProof()), verifier)) {
                    return reject("bad_session_proof", "The request was not signed by your browser session.");
                }
                Timestamp mfa = rs.getTimestamp("mfa_verified_at");
                Timestamp step = rs.getTimestamp("step_up_at");
                boolean elevated = mfa != null && mfa.toInstant().isAfter(now.minus(MFA_WINDOW));
                boolean steppedUp = elevated && step != null && step.toInstant().isAfter(now.minus(STEP_UP_WINDOW));
                boolean pluginAdmin = rs.getBoolean("plugin_admin");
                boolean serverOp = rs.getBoolean("server_op");
                UUID captainTeam = rs.getObject("captain_team", UUID.class);
                Actor actor = new Actor(sessionAccount, rs.getString("username"), cmd.actorSessionId(),
                        pluginAdmin || serverOp, serverOp, captainTeam, elevated, steppedUp);

                switch (spec.capability()) {
                    case SELF -> {
                    }
                    case CAPTAIN -> {
                        if (captainTeam == null) {
                            return reject("actor_not_authorized", "Only a team captain can do this.");
                        }
                    }
                    case ADMIN_UNELEVATED -> {
                        if (!actor.pluginAdmin()) {
                            return reject("actor_not_authorized", "Only admins can request admin codes.");
                        }
                    }
                    case ADMIN, OPERATOR -> {
                        if (!actor.pluginAdmin() || (spec.capability() == WebCommandCatalog.Capability.OPERATOR && !serverOp)) {
                            return reject("actor_not_authorized", spec.capability() == WebCommandCatalog.Capability.OPERATOR
                                    ? "Only server operators can do this." : "Your account is no longer an admin.");
                        }
                        if (!elevated) {
                            return reject("mfa_required", "Verify your admin email code first.");
                        }
                        AdminPolicyGuard.Decision decision = policyGuard.evaluate(conn, cmd, spec, params, sessionAccount);
                        if (decision.denied()) {
                            return reject(decision.code(), decision.detail());
                        }
                        if (decision.stepUp() && !steppedUp) {
                            return reject("step_up_required", "This action needs a fresh email code (valid 30 minutes).");
                        }
                    }
                }
                return new AuthorizationResult(actor, null);
            }
        }
    }

    private static AuthorizationResult reject(String code, String detail) {
        return new AuthorizationResult(null, Outcome.rejected(code, detail));
    }

    private boolean exceededRateLimit(UUID accountId) throws SQLException {
        try (Connection conn = pool.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "SELECT count(*) FROM web_commands WHERE actor_account_id = ? AND submitted_at > now() - interval '10 minutes'")) {
            stmt.setObject(1, accountId);
            try (ResultSet rs = stmt.executeQuery()) {
                rs.next();
                return rs.getLong(1) > policy.number(com.larpsmp.moneyevent.policy.PolicyCatalog.COMMANDS_PER_10_MIN);
            }
        }
    }

    private void markDispatched(UUID id) throws SQLException {
        try (Connection conn = pool.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "UPDATE web_commands SET dispatched_at = now() WHERE id = ? AND claimed_by = ? AND status = 'PROCESSING'")) {
            stmt.setObject(1, id);
            stmt.setString(2, instanceId);
            if (stmt.executeUpdate() != 1) {
                throw new SQLException("lost ownership of command " + id + " before dispatch");
            }
        }
    }

    private void renewLease(UUID id) {
        try (Connection conn = pool.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "UPDATE web_commands SET lease_until = now() + make_interval(secs => ?) WHERE id = ? AND claimed_by = ?")) {
            stmt.setInt(1, LEASE_SECONDS);
            stmt.setObject(2, id);
            stmt.setString(3, instanceId);
            stmt.executeUpdate();
        } catch (SQLException exception) {
            logger.log(Level.WARNING, "Lease renewal failed for " + id, exception);
        }
    }

    private static final class ShutdownDuringDispatch extends Exception {
    }

    private final class DispatchImpl implements Dispatch {
        private final long deadlineNanos;
        private final UUID commandId;
        private volatile boolean expired;

        DispatchImpl(long deadlineNanos, UUID commandId) {
            this.deadlineNanos = deadlineNanos;
            this.commandId = commandId;
        }

        @Override
        public <T> @Nullable T onMain(java.util.function.Supplier<T> task) throws Exception {
            CompletableFuture<T> future = new CompletableFuture<>();
            mainThread.run(() -> {
                if (System.nanoTime() >= deadlineNanos) {
                    expired = true;
                    future.complete(null);
                    return;
                }
                try {
                    future.complete(task.get());
                } catch (Throwable throwable) {
                    future.completeExceptionally(throwable);
                }
            });
            long waitedSinceStop = 0;
            while (true) {
                try {
                    return future.get(5, TimeUnit.SECONDS);
                } catch (TimeoutException timeout) {
                    renewLease(commandId);
                    if (!running.get()) {
                        waitedSinceStop += 5;
                        if (waitedSinceStop >= 5) {
                            throw new ShutdownDuringDispatch();
                        }
                    }
                } catch (ExecutionException exception) {
                    Throwable cause = exception.getCause();
                    if (cause instanceof Exception e) {
                        throw e;
                    }
                    throw new RuntimeException(cause);
                }
            }
        }
    }

    /** Write the result and the audit row in one transaction, fenced on ownership. */
    void finish(Claimed cmd, Outcome outcome) {
        for (int attempt = 1; attempt <= 3; attempt++) {
            try (Connection conn = pool.getConnection()) {
                conn.setAutoCommit(false);
                try {
                    int updated;
                    try (PreparedStatement stmt = conn.prepareStatement("""
                            UPDATE web_commands SET status = ?, finished_at = now(), error_code = ?, error_detail = ?,
                                   result = ?::jsonb, secret_payload = NULL, session_proof = NULL
                            WHERE id = ? AND claimed_by = ? AND status = 'PROCESSING'
                            """)) {
                        stmt.setString(1, outcome.status());
                        stmt.setString(2, outcome.errorCode());
                        stmt.setString(3, truncate(outcome.errorDetail(), 500));
                        stmt.setString(4, outcome.result() == null ? null : outcome.result().toString());
                        stmt.setObject(5, cmd.id());
                        stmt.setString(6, instanceId);
                        updated = stmt.executeUpdate();
                    }
                    if (updated == 0) {
                        conn.rollback();
                        logger.warning("Web command " + cmd.id() + " is no longer owned by this processor; result "
                                + outcome.status() + " not written.");
                        return;
                    }
                    if (outcome.audit()) {
                        String label = lookupUsername(conn, cmd.actorAccountId());
                        insertAudit(conn, cmd.id(), cmd.type(), cmd.actorAccountId(), label, cmd.reason(),
                                cmd.payloadJson(), outcome);
                    }
                    conn.commit();
                } catch (SQLException exception) {
                    conn.rollback();
                    throw exception;
                }
                if ("APPLIED".equals(outcome.status())) {
                    notifyChange(cmd.type());
                }
                return;
            } catch (SQLException exception) {
                logger.log(attempt == 3 ? Level.SEVERE : Level.WARNING,
                        "Could not record the result of web command " + cmd.id() + " (attempt " + attempt + ")", exception);
                sleep(250 * attempt);
            }
        }
        lastError = "Could not record result of " + cmd.id();
    }

    private void notifyChange(String type) {
        try (Connection conn = pool.getConnection();
             PreparedStatement stmt = conn.prepareStatement("SELECT pg_notify('larp_changes', ?)")) {
            stmt.setString(1, type);
            stmt.execute();
        } catch (SQLException exception) {
            logger.log(Level.FINE, "pg_notify larp_changes failed", exception);
        }
        try {
            changeListener.accept(type);
        } catch (RuntimeException exception) {
            logger.log(Level.WARNING, "Change listener failed", exception);
        }
    }

    private static String lookupUsername(Connection conn, UUID accountId) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement("SELECT username FROM accounts WHERE id = ?")) {
            stmt.setObject(1, accountId);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getString(1) : "unknown";
            }
        }
    }

    private void insertAudit(Connection conn, UUID commandId, String type, UUID actor, String actorLabel,
                             @Nullable String reason, @Nullable String payloadJson, Outcome outcome) throws SQLException {
        String targetKind = null;
        String targetId = null;
        CommandSpec spec = catalog.find(type).orElse(null);
        if (spec != null && spec.targetParam() != null && payloadJson != null) {
            try {
                JsonObject payload = JsonParser.parseString(payloadJson).getAsJsonObject();
                String targetParam = spec.targetParam();
                if (payload.has(targetParam)) {
                    targetKind = "player".equals(targetParam) ? "account" : targetParam;
                    targetId = payload.get(targetParam).getAsString();
                }
            } catch (RuntimeException ignored) {
                // malformed payloads were rejected; the audit row simply carries no target
            }
        }
        JsonObject after = outcome.auditAfter() != null ? outcome.auditAfter() : new JsonObject();
        if (!after.has("payload") && payloadJson != null && spec != null) {
            try {
                after.add("payload", JsonParser.parseString(payloadJson));
            } catch (RuntimeException ignored) {
                // skip
            }
        }
        if (outcome.result() != null && outcome.result().has("messages")) {
            after.add("messages", outcome.result().get("messages"));
        }
        try (PreparedStatement stmt = conn.prepareStatement("""
                INSERT INTO admin_audit_events (origin, actor_account_id, actor_label, action, target_kind, target_id,
                                                reason, before_state, after_state, outcome, command_id)
                VALUES ('WEB', ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?)
                """)) {
            stmt.setObject(1, actor);
            stmt.setString(2, actorLabel);
            stmt.setString(3, type);
            stmt.setString(4, targetKind);
            stmt.setString(5, targetId);
            stmt.setString(6, reason);
            stmt.setString(7, outcome.auditBefore() == null ? null : outcome.auditBefore().toString());
            stmt.setString(8, after.toString());
            stmt.setString(9, outcome.errorCode() == null ? outcome.status() : outcome.status() + ":" + outcome.errorCode());
            stmt.setObject(10, commandId);
            stmt.executeUpdate();
        }
    }

    /** Queue depth for the heartbeat (off main). */
    public int queueDepth() {
        try (Connection conn = pool.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "SELECT count(*) FROM web_commands WHERE status IN ('PENDING', 'PROCESSING')");
             ResultSet rs = stmt.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        } catch (SQLException exception) {
            return -1;
        }
    }

    static String sha256Hex(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private static @Nullable String truncate(@Nullable String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
