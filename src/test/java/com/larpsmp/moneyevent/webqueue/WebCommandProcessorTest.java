package com.larpsmp.moneyevent.webqueue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.JsonObject;
import com.larpsmp.moneyevent.admin.AdminOperations;
import com.larpsmp.moneyevent.wallet.TestDatabaseSupport.RegisteredPlayer;
import com.larpsmp.moneyevent.wallet.TestDatabaseSupport;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Integration tests for the web command queue against the real {@code *_test} Postgres:
 * claim, authorisation, validation, expiry, secret scrubbing, audit, money idempotency and
 * restart recovery. The main thread is simulated inline.
 */
final class WebCommandProcessorTest {

    private static final Logger LOG = Logger.getLogger("WebCommandProcessorTest");
    private static final String PROOF = "proof-" + UUID.randomUUID();

    private TestDatabaseSupport.Fixture fixture;
    private WebCommandCatalog catalog;
    private final List<UUID> accountIds = new ArrayList<>();
    private final AtomicInteger executed = new AtomicInteger();
    private final AtomicInteger mainRuns = new AtomicInteger();

    @BeforeEach
    void setUp() throws Exception {
        fixture = TestDatabaseSupport.open("WebCommandProcessorTest");
        assumeTrue(fixture != null, "test database not available");
        catalog = WebCommandCatalog.loadBundled();
        // Leftover PENDING rows from an aborted run would be claimed before ours.
        sql("UPDATE web_commands SET status = 'CANCELLED', finished_at = now() WHERE status IN ('PENDING', 'PROCESSING')");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (fixture == null) {
            return;
        }
        try (Connection c = fixture.dataSource().getConnection()) {
            for (UUID id : teamsToDelete) {
                exec(c, "DELETE FROM team_memberships WHERE team_id = ?", id);
                exec(c, "DELETE FROM teams WHERE id = ?", id);
            }
            for (UUID id : accountIds) {
                exec(c, "DELETE FROM admin_audit_events WHERE actor_account_id = ?", id);
                exec(c, "DELETE FROM web_commands WHERE actor_account_id = ?", id);
            }
            for (UUID id : accountIds) {
                exec(c, "DELETE FROM web_sessions WHERE account_id = ?", id);
            }
        }
        fixture.close();
    }

    // --- helpers ---

    private UUID account(RegisteredPlayer player) throws Exception {
        UUID id = fixture.accountId(player);
        accountIds.add(id);
        return id;
    }

    private void makeAdmin(UUID accountId, boolean operator) throws Exception {
        sql("INSERT INTO account_plugin_admins (account_id) VALUES (?)", accountId);
        if (operator) {
            sql("INSERT INTO account_server_operators (account_id) VALUES (?)", accountId);
        }
    }

    /** Session with the given MFA / step-up ages in minutes (null = never). */
    private UUID session(UUID accountId, @Nullable Integer mfaAgeMinutes, @Nullable Integer stepUpAgeMinutes)
            throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = fixture.dataSource().getConnection();
             PreparedStatement s = c.prepareStatement("""
                     INSERT INTO web_sessions (id, account_id, token_hash, command_verifier, idle_expires_at,
                                               absolute_expires_at, mfa_verified_at, step_up_at)
                     VALUES (?, ?, ?, ?, now() + interval '1 hour', now() + interval '1 day',
                             CASE WHEN ?::int IS NULL THEN NULL ELSE now() - make_interval(mins => ?::int) END,
                             CASE WHEN ?::int IS NULL THEN NULL ELSE now() - make_interval(mins => ?::int) END)
                     """)) {
            s.setObject(1, id);
            s.setObject(2, accountId);
            s.setString(3, "hash-" + id);
            s.setString(4, WebCommandProcessor.sha256Hex(PROOF));
            s.setObject(5, mfaAgeMinutes);
            s.setObject(6, mfaAgeMinutes);
            s.setObject(7, stepUpAgeMinutes);
            s.setObject(8, stepUpAgeMinutes);
            s.executeUpdate();
        }
        return id;
    }

    private UUID submit(String type, String payload, UUID actor, UUID session, @Nullable String proof,
                        @Nullable String reason, @Nullable String secret) throws Exception {
        return submit(type, 1, payload, actor, session, proof, reason, secret, 0);
    }

    private UUID submit(String type, int version, String payload, UUID actor, UUID session, @Nullable String proof,
                        @Nullable String reason, @Nullable String secret, int ageSeconds) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = fixture.dataSource().getConnection();
             PreparedStatement s = c.prepareStatement("""
                     INSERT INTO web_commands (id, idempotency_key, type, version, payload, payload_hash, secret_payload,
                                               session_proof, actor_account_id, actor_session_id, reason, submitted_at)
                     VALUES (?, ?, ?, ?, ?::jsonb, 'h', ?::jsonb, ?, ?, ?, ?, now() - make_interval(secs => ?))
                     """)) {
            s.setObject(1, id);
            s.setString(2, id.toString());
            s.setString(3, type);
            s.setInt(4, version);
            s.setString(5, payload);
            s.setString(6, secret);
            s.setString(7, proof);
            s.setObject(8, actor);
            s.setObject(9, session);
            s.setString(10, reason);
            s.setInt(11, ageSeconds);
            s.executeUpdate();
        }
        return id;
    }

    private record Row(String status, @Nullable String errorCode, @Nullable String result,
                       boolean secretPresent, boolean proofPresent) {
    }

    private Row row(UUID id) throws Exception {
        try (Connection c = fixture.dataSource().getConnection();
             PreparedStatement s = c.prepareStatement(
                     "SELECT status, error_code, result::text, secret_payload IS NOT NULL, session_proof IS NOT NULL "
                             + "FROM web_commands WHERE id = ?")) {
            s.setObject(1, id);
            try (ResultSet rs = s.executeQuery()) {
                assertTrue(rs.next());
                return new Row(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getBoolean(5));
            }
        }
    }

    private long count(String query, Object... args) throws Exception {
        try (Connection c = fixture.dataSource().getConnection();
             PreparedStatement s = c.prepareStatement(query)) {
            for (int i = 0; i < args.length; i++) {
                s.setObject(i + 1, args[i]);
            }
            try (ResultSet rs = s.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private void sql(String query, Object... args) throws Exception {
        try (Connection c = fixture.dataSource().getConnection()) {
            exec(c, query, args);
        }
    }

    private static void exec(Connection c, String query, Object... args) throws Exception {
        try (PreparedStatement s = c.prepareStatement(query)) {
            for (int i = 0; i < args.length; i++) {
                s.setObject(i + 1, args[i]);
            }
            s.executeUpdate();
        }
    }

    /** A stub executor that only counts and runs one no-op on the "main thread". */
    private WebCommandProcessor stubProcessor() {
        WebCommandProcessor.Executor executor = (command, spec, params, reason, actor, dispatch) -> {
            executed.incrementAndGet();
            dispatch.onMain(() -> Boolean.TRUE);
            JsonObject result = new JsonObject();
            result.addProperty("secretSeen", command.secretJson());
            return WebCommandProcessor.Outcome.applied(result);
        };
        return processor(executor);
    }

    private com.larpsmp.moneyevent.policy.PolicyService policy = com.larpsmp.moneyevent.policy.PolicyService.defaults();

    private WebCommandProcessor processor(WebCommandProcessor.Executor executor) {
        return new WebCommandProcessor(new WebCommandProcessor.ListenConfig("jdbc:unused", null, null),
                fixture.dataSource(), catalog, executor,
                task -> {
                    mainRuns.incrementAndGet();
                    task.run();
                },
                "test-" + UUID.randomUUID(), LOG, policy);
    }

    private WebCommandProcessor moneyProcessor() {
        AdminOperations ops = new AdminOperations(fixture.money(), fixture.accounts(), LOG);
        WebCommandHandlers handlers = new WebCommandHandlers(
                (source, args) -> {
                    throw new AssertionError("no /larp command expected");
                },
                ops, fixture.money(), fixture.accounts(), null, null, null, null, null, null,
                (uuid, message) -> { }, LOG);
        return processor(handlers);
    }

    private long balance(UUID accountId) throws Exception {
        return fixture.money().accountByAccountId(accountId).orElseThrow().balance();
    }

    // --- authorisation ---

    @Test
    void elevatedAdminCommandIsAppliedAndAudited() throws Exception {
        UUID admin = account(fixture.register("wcpa"));
        makeAdmin(admin, false);
        UUID session = session(admin, 5, null);
        UUID id = submit("capture.start", "{}", admin, session, PROOF, null, null);

        WebCommandProcessor processor = stubProcessor();
        assertTrue(processor.claimAndProcess());

        Row row = row(id);
        assertEquals("APPLIED", row.status());
        assertEquals(1, executed.get());
        assertFalse(row.proofPresent(), "session proof must be cleared at claim");
        assertEquals(1, count("SELECT count(*) FROM admin_audit_events WHERE command_id = ? AND origin = 'WEB'", id));
        assertFalse(processor.claimAndProcess(), "queue should now be empty");
    }

    @Test
    void wrongProofIsRejectedWithoutExecuting() throws Exception {
        UUID admin = account(fixture.register("wcpb"));
        makeAdmin(admin, false);
        UUID session = session(admin, 5, null);
        UUID missing = submit("capture.start", "{}", admin, session, null, null, null);
        UUID wrong = submit("capture.start", "{}", admin, session, "forged", null, null);

        WebCommandProcessor processor = stubProcessor();
        processor.claimAndProcess();
        processor.claimAndProcess();

        assertEquals("bad_session_proof", row(missing).errorCode());
        assertEquals("bad_session_proof", row(wrong).errorCode());
        assertEquals("REJECTED", row(wrong).status());
        assertEquals(0, executed.get());
    }

    @Test
    void sessionOfAnotherAccountIsRejected() throws Exception {
        UUID admin = account(fixture.register("wcpc"));
        UUID victim = account(fixture.register("wcpd"));
        makeAdmin(admin, false);
        UUID adminSession = session(admin, 5, null);
        // A non-admin submits using the admin's session id (and even the right proof).
        UUID id = submit("capture.start", "{}", victim, adminSession, PROOF, null, null);

        stubProcessor().claimAndProcess();

        assertEquals("bad_session", row(id).errorCode());
        assertEquals(0, executed.get());
    }

    @Test
    void revokedOrExpiredSessionIsRejected() throws Exception {
        UUID admin = account(fixture.register("wcpe"));
        makeAdmin(admin, false);
        UUID revoked = session(admin, 5, null);
        sql("UPDATE web_sessions SET revoked_at = now(), revoke_reason = 'logout' WHERE id = ?", revoked);
        UUID expired = session(admin, 5, null);
        sql("UPDATE web_sessions SET idle_expires_at = now() - interval '1 second' WHERE id = ?", expired);
        UUID a = submit("capture.start", "{}", admin, revoked, PROOF, null, null);
        UUID b = submit("capture.start", "{}", admin, expired, PROOF, null, null);

        WebCommandProcessor processor = stubProcessor();
        processor.claimAndProcess();
        processor.claimAndProcess();

        assertEquals("bad_session", row(a).errorCode());
        assertEquals("bad_session", row(b).errorCode());
        assertEquals(0, executed.get());
    }

    @Test
    void nonAdminCannotRunAdminCommands() throws Exception {
        UUID player = account(fixture.register("wcpf"));
        UUID session = session(player, 5, 5);
        UUID id = submit("capture.start", "{}", player, session, PROOF, null, null);

        stubProcessor().claimAndProcess();

        assertEquals("actor_not_authorized", row(id).errorCode());
        assertEquals(0, executed.get());
    }

    @Test
    void adminRoleAloneAuthorisesOrdinaryCommandsWithoutAnyEmailCode() throws Exception {
        UUID admin = account(fixture.register("wcpg"));
        makeAdmin(admin, false);
        // A brand-new login (no code ever entered) and a session whose old MFA timestamp is long stale.
        UUID fresh = session(admin, null, null);
        UUID legacyStale = session(admin, 13 * 60, null);
        UUID a = submit("capture.start", "{}", admin, fresh, PROOF, null, null);
        UUID b = submit("capture.start", "{}", admin, legacyStale, PROOF, null, null);

        WebCommandProcessor processor = stubProcessor();
        processor.claimAndProcess();
        processor.claimAndProcess();

        assertEquals("APPLIED", row(a).status());
        assertEquals("APPLIED", row(b).status());
        assertEquals(2, executed.get());
    }

    @Test
    void revokingTheAdminRoleTakesEffectOnTheNextCommandOfAnExistingSession() throws Exception {
        UUID admin = account(fixture.register("wcpg2"));
        makeAdmin(admin, false);
        UUID session = session(admin, null, null);
        UUID before = submit("capture.start", "{}", admin, session, PROOF, null, null);
        WebCommandProcessor processor = stubProcessor();
        processor.claimAndProcess();
        assertEquals("APPLIED", row(before).status());

        sql("DELETE FROM account_plugin_admins WHERE account_id = ?", admin);
        UUID after = submit("capture.start", "{}", admin, session, PROOF, null, null);
        processor.claimAndProcess();

        assertEquals("actor_not_authorized", row(after).errorCode());
        assertEquals(1, executed.get());
    }

    @Test
    void stepUpIsIndependentOfAnyElevation() throws Exception {
        UUID admin = account(fixture.register("wcpg3"));
        makeAdmin(admin, false);
        UUID target = account(fixture.registerCompetitor("wcpg4"));
        // No MFA timestamp at all, only a fresh step-up code.
        UUID steppedUp = session(admin, null, 5);
        UUID notSteppedUp = session(admin, null, null);
        String name = nameOf(target);
        UUID ok = submit("money.give", "{\"player\":\"" + name + "\",\"amount\":101}", admin, steppedUp, PROOF, "test", null);
        UUID refused = submit("money.give", "{\"player\":\"" + name + "\",\"amount\":101}", admin, notSteppedUp, PROOF, "test", null);
        WebCommandProcessor processor = stubProcessor();
        processor.claimAndProcess();
        processor.claimAndProcess();
        assertEquals("APPLIED", row(ok).status());
        assertEquals("step_up_required", row(refused).errorCode());
    }

    @Test
    void anyAdminMayAskForAStepUpCodeButAPlayerMayNot() throws Exception {
        UUID admin = account(fixture.register("wcpg5"));
        makeAdmin(admin, false);
        UUID player = account(fixture.register("wcpg6"));
        UUID ok = submit("auth.mfa.request", "{\"purpose\":\"step_up\"}", admin, session(admin, null, null), PROOF, null, null);
        UUID no = submit("auth.mfa.request", "{\"purpose\":\"step_up\"}", player, session(player, null, null), PROOF, null, null);
        WebCommandProcessor processor = stubProcessor();
        processor.claimAndProcess();
        processor.claimAndProcess();
        assertEquals("APPLIED", row(ok).status());
        assertEquals("actor_not_authorized", row(no).errorCode());
    }

    // --- administrator delegation ---

    @Test
    void anAdminCanGrantAndRevokeAdminButOnlyWithAFreshCode() throws Exception {
        UUID admin = account(fixture.register("wcpd1"));
        makeAdmin(admin, false);
        UUID someone = account(fixture.register("wcpd2"));
        String name = nameOf(someone);
        UUID noCode = submit("admin.grant", "{\"player\":\"" + name + "\"}", admin, session(admin, null, null), PROOF, "test", null);
        UUID grant = submit("admin.grant", "{\"player\":\"" + name + "\"}", admin, session(admin, null, 5), PROOF, "new co-admin", null);
        UUID revoke = submit("admin.revoke", "{\"player\":\"" + name + "\"}", admin, session(admin, null, 5), PROOF, "test", null);
        WebCommandProcessor processor = stubProcessor();
        processor.claimAndProcess();
        processor.claimAndProcess();
        processor.claimAndProcess();
        assertEquals("step_up_required", row(noCode).errorCode());
        assertEquals("APPLIED", row(grant).status());
        assertEquals("APPLIED", row(revoke).status());
    }

    @Test
    void anAdminCannotRevokeTheirOwnAdminRoleFromTheWebsite() throws Exception {
        UUID admin = account(fixture.register("wcpd3"));
        makeAdmin(admin, false);
        // Self-standing policy allowed: the lock-out guard must still refuse.
        policy = com.larpsmp.moneyevent.policy.PolicyService.withValues(Map.of(
                com.larpsmp.moneyevent.policy.PolicyCatalog.SELF_STANDING, "allow"));
        UUID id = submit("admin.revoke", "{\"player\":\"" + nameOf(admin) + "\"}", admin, session(admin, null, 5), PROOF, "test", null);
        stubProcessor().claimAndProcess();
        assertEquals("self_revoke", row(id).errorCode());
        assertEquals(0, executed.get());
    }

    @Test
    void aCompetingAdminCannotMakeATeammateAnAdmin() throws Exception {
        UUID admin = account(fixture.registerCompetitor("wcpd4"));
        UUID mate = account(fixture.registerCompetitor("wcpd5"));
        makeAdmin(admin, false);
        putOnTeam(newTeam(), admin, mate);
        policy = com.larpsmp.moneyevent.policy.PolicyService.withValues(Map.of(
                com.larpsmp.moneyevent.policy.PolicyCatalog.TEAM_STANDING, "deny"));
        UUID id = submit("admin.grant", "{\"player\":\"" + nameOf(mate) + "\"}", admin, session(admin, null, 5), PROOF, "test", null);
        stubProcessor().claimAndProcess();
        assertEquals("competing_admin_appoint", row(id).errorCode());
    }

    @Test
    void aCompetingAdminCannotAppointOrRemoveAnyAdminEvenWithPermissivePolicy() throws Exception {
        UUID admin = account(fixture.registerCompetitor("wcpd6"));
        UUID outsider = account(fixture.register("wcpd7"));
        makeAdmin(admin, false);
        putOnTeam(newTeam(), admin);
        policy = com.larpsmp.moneyevent.policy.PolicyService.withValues(Map.of(
                com.larpsmp.moneyevent.policy.PolicyCatalog.TEAM_STANDING, "allow"));
        UUID id = submit("admin.grant", "{\"player\":\"" + nameOf(outsider) + "\"}", admin, session(admin, null, 5), PROOF, "test", null);
        stubProcessor().claimAndProcess();
        assertEquals("competing_admin_appoint", row(id).errorCode());
        UUID revoke = submit("admin.revoke", "{\"player\":\"" + nameOf(outsider) + "\"}", admin, session(admin, null, 5), PROOF, "test", null);
        stubProcessor().claimAndProcess();
        assertEquals("competing_admin_appoint", row(revoke).errorCode());
        assertEquals(0, executed.get());
    }

    @Test
    void aCompetingOperatorMayStillAppointAnAdmin() throws Exception {
        UUID op = account(fixture.registerCompetitor("wcpd8"));
        UUID outsider = account(fixture.register("wcpd9"));
        makeAdmin(op, true);
        putOnTeam(newTeam(), op);
        policy = com.larpsmp.moneyevent.policy.PolicyService.withValues(Map.of(
                com.larpsmp.moneyevent.policy.PolicyCatalog.TEAM_STANDING, "allow"));
        UUID id = submit("admin.grant", "{\"player\":\"" + nameOf(outsider) + "\"}", op, session(op, null, 5), PROOF, "test", null);
        stubProcessor().claimAndProcess();
        assertEquals("APPLIED", row(id).status());
    }

    @Test
    void stepUpIsRequiredForLargeOrSensitiveActions() throws Exception {
        UUID admin = account(fixture.register("wcph"));
        makeAdmin(admin, false);
        UUID target = account(fixture.registerCompetitor("wcpi"));
        UUID elevatedOnly = session(admin, 5, null);
        UUID staleStep = session(admin, 5, 31);
        String targetName = fixture.accounts().findById(target).orElseThrow().username();
        UUID big = submit("money.give", "{\"player\":\"" + targetName + "\",\"amount\":101}", admin, elevatedOnly,
                PROOF, "test", null);
        UUID set = submit("money.set", "{\"player\":\"" + targetName + "\",\"amount\":5,\"expectedBalance\":0}",
                admin, staleStep, PROOF, "test", null);

        WebCommandProcessor processor = stubProcessor();
        processor.claimAndProcess();
        processor.claimAndProcess();

        assertEquals("step_up_required", row(big).errorCode());
        assertEquals("step_up_required", row(set).errorCode());
        assertEquals(0, executed.get());
    }

    // --- platform policy ---

    private void putOnTeam(UUID team, UUID... members) throws Exception {
        for (UUID member : members) {
            sql("DELETE FROM team_memberships WHERE account_id = ?", member);
            sql("INSERT INTO team_memberships (team_id, account_id) VALUES (?, ?)", team, member);
        }
    }

    private UUID newTeam() throws Exception {
        UUID id = UUID.randomUUID();
        String slug = "pol" + id.toString().substring(0, 8);
        sql("INSERT INTO teams (id, slug, display_name, color) VALUES (?, ?, ?, 'blue')", id, slug, slug);
        teamsToDelete.add(id);
        return id;
    }

    private final List<UUID> teamsToDelete = new ArrayList<>();

    private String nameOf(UUID accountId) throws Exception {
        return fixture.accounts().findById(accountId).orElseThrow().username();
    }

    @Test
    void anAdminCannotChangeTheirOwnMoneyByDefaultButPolicyCanAllowIt() throws Exception {
        UUID admin = account(fixture.registerCompetitor("wcpp1"));
        makeAdmin(admin, false);
        UUID session = session(admin, 5, 5);
        String me = nameOf(admin);
        UUID denied = submit("money.give", "{\"player\":\"" + me + "\",\"amount\":1}", admin, session, PROOF, "test", null);
        stubProcessor().claimAndProcess();
        assertEquals("policy_denied", row(denied).errorCode());
        assertEquals(0, executed.get());

        policy = com.larpsmp.moneyevent.policy.PolicyService.withValues(Map.of(
                com.larpsmp.moneyevent.policy.PolicyCatalog.SELF_MONEY, "allow"));
        UUID allowed = submit("money.give", "{\"player\":\"" + me + "\",\"amount\":1}", admin, session, PROOF, "test", null);
        stubProcessor().claimAndProcess();
        assertEquals("APPLIED", row(allowed).status());
    }

    @Test
    void moneyOnATeammateNeedsAFreshCodeButAnotherTeamDoesNot() throws Exception {
        UUID admin = account(fixture.registerCompetitor("wcpp2"));
        UUID mate = account(fixture.registerCompetitor("wcpp3"));
        UUID other = account(fixture.registerCompetitor("wcpp4"));
        makeAdmin(admin, false);
        UUID home = newTeam();
        putOnTeam(home, admin, mate);
        putOnTeam(newTeam(), other);
        UUID noStep = session(admin, 5, null);
        UUID toMate = submit("money.give", "{\"player\":\"" + nameOf(mate) + "\",\"amount\":1}", admin, noStep, PROOF, "test", null);
        UUID toOther = submit("money.give", "{\"player\":\"" + nameOf(other) + "\",\"amount\":1}", admin, noStep, PROOF, "test", null);
        WebCommandProcessor processor = stubProcessor();
        processor.claimAndProcess();
        processor.claimAndProcess();
        assertEquals("step_up_required", row(toMate).errorCode());
        assertEquals("APPLIED", row(toOther).status());
    }

    @Test
    void playerStandingChangesOnYourselfFollowPolicy() throws Exception {
        UUID admin = account(fixture.registerCompetitor("wcpp5"));
        makeAdmin(admin, false);
        UUID noStep = session(admin, 5, null);
        UUID own = submit("tier.set", "{\"player\":\"" + nameOf(admin) + "\",\"tier\":2}", admin, noStep, PROOF, null, null);
        stubProcessor().claimAndProcess();
        assertEquals("step_up_required", row(own).errorCode());

        policy = com.larpsmp.moneyevent.policy.PolicyService.withValues(Map.of(
                com.larpsmp.moneyevent.policy.PolicyCatalog.SELF_STANDING, "deny"));
        UUID again = submit("tier.set", "{\"player\":\"" + nameOf(admin) + "\",\"tier\":2}", admin, noStep, PROOF, null, null);
        stubProcessor().claimAndProcess();
        assertEquals("policy_denied", row(again).errorCode());
    }

    @Test
    void splittingABigChangeIntoSmallOnesTripsTheRunningTotalAndTheCap() throws Exception {
        UUID admin = account(fixture.register("wcpp6"));
        UUID target = account(fixture.registerCompetitor("wcpp7"));
        makeAdmin(admin, false);
        UUID noStep = session(admin, 5, null);
        String name = nameOf(target);
        // Two earlier $60 changes already APPLIED inside the window: $120 > $100, so the next one needs a code.
        for (int i = 0; i < 2; i++) {
            UUID earlier = submit("money.give", "{\"player\":\"" + name + "\",\"amount\":60}", admin,
                    session(admin, 5, 5), PROOF, "test", null);
            sql("UPDATE web_commands SET status = 'APPLIED', finished_at = now() WHERE id = ?", earlier);
        }
        UUID next = submit("money.give", "{\"player\":\"" + name + "\",\"amount\":5}", admin, noStep, PROOF, "test", null);
        stubProcessor().claimAndProcess();
        assertEquals("step_up_required", row(next).errorCode());

        policy = com.larpsmp.moneyevent.policy.PolicyService.withValues(Map.of(
                com.larpsmp.moneyevent.policy.PolicyCatalog.MONEY_WINDOW_CAP, "150"));
        UUID over = submit("money.give", "{\"player\":\"" + name + "\",\"amount\":40}", admin,
                session(admin, 5, 5), PROOF, "test", null);
        stubProcessor().claimAndProcess();
        assertEquals("policy_money_cap", row(over).errorCode());
        assertEquals(0, executed.get());
    }

    @Test
    void policySetIsOperatorOnlyAndNeedsAFreshCode() throws Exception {
        UUID admin = account(fixture.register("wcpp8"));
        makeAdmin(admin, false);
        UUID op = account(fixture.register("wcpp9"));
        makeAdmin(op, true);
        UUID byAdmin = submit("policy.set", "{\"setting\":\"admin.self.money\",\"value\":\"allow\"}", admin,
                session(admin, 5, 5), PROOF, null, null);
        UUID stale = submit("policy.set", "{\"setting\":\"admin.self.money\",\"value\":\"allow\"}", op,
                session(op, 5, 31), PROOF, null, null);
        WebCommandProcessor processor = stubProcessor();
        processor.claimAndProcess();
        processor.claimAndProcess();
        assertEquals("actor_not_authorized", row(byAdmin).errorCode());
        assertEquals("step_up_required", row(stale).errorCode());
        assertEquals(0, executed.get());
    }

    @Test
    void operatorCommandsNeedServerOperator() throws Exception {
        UUID admin = account(fixture.register("wcpj"));
        makeAdmin(admin, false);
        UUID session = session(admin, 5, 5);
        UUID id = submit("policy.set", "{\"setting\":\"admin.self.money\",\"value\":\"allow\"}", admin, session, PROOF, null, null);

        stubProcessor().claimAndProcess();

        assertEquals("actor_not_authorized", row(id).errorCode());
        assertEquals(0, executed.get());
    }

    // --- validation, expiry, secrets ---

    @Test
    void unknownTypesVersionsAndInvalidPayloadsAreRejected() throws Exception {
        UUID admin = account(fixture.register("wcpk"));
        makeAdmin(admin, false);
        UUID session = session(admin, 5, 5);
        UUID unknown = submit("money.print", "{}", admin, session, PROOF, null, null);
        UUID version = submit("capture.start", 2, "{}", admin, session, PROOF, null, null, 0);
        UUID extraField = submit("capture.start", "{\"point\":\"a\",\"x\":1}", admin, session, PROOF, null, null);
        UUID injection = submit("team.rename", "{\"team\":\"red\",\"name\":\"a b; op me\"}", admin, session,
                PROOF, null, null);
        UUID noReason = submit("money.give", "{\"player\":\"abc\",\"amount\":1}", admin, session, PROOF, null, null);

        WebCommandProcessor processor = stubProcessor();
        for (int i = 0; i < 5; i++) {
            processor.claimAndProcess();
        }

        assertEquals("unsupported_command", row(unknown).errorCode());
        assertEquals("unsupported_version", row(version).errorCode());
        assertEquals("invalid_payload", row(extraField).errorCode());
        assertEquals("invalid_payload", row(injection).errorCode());
        assertEquals("invalid_payload", row(noReason).errorCode());
        assertEquals(0, executed.get());
    }

    @Test
    void overdueCommandsExpireWithoutRunning() throws Exception {
        UUID admin = account(fixture.register("wcpl"));
        makeAdmin(admin, false);
        UUID session = session(admin, 5, null);
        // capture.start has a 60 s TTL: 90 s old is past its deadline but inside the 300 s sweep cap.
        UUID id = submit("capture.start", 1, "{}", admin, session, PROOF, null, null, 90);

        stubProcessor().claimAndProcess();

        assertEquals("EXPIRED", row(id).status());
        assertEquals(0, executed.get());
        assertEquals(0, mainRuns.get());
    }

    @Test
    void aQueuedCommandCancelledFromTheWebsiteNeverRuns() throws Exception {
        UUID admin = account(fixture.register("wcpc1"));
        makeAdmin(admin, false);
        UUID session = session(admin, null, null);
        UUID id = submit("capture.start", "{}", admin, session, PROOF, null, null);
        // What the website's "Cancel" does (its role may only set this column).
        sql("UPDATE web_commands SET cancel_requested_at = now() WHERE id = ? AND status = 'PENDING'", id);

        WebCommandProcessor processor = stubProcessor();
        assertFalse(processor.claimAndProcess(), "a cancel-requested command is never claimed");
        processor.sweep();

        Row row = row(id);
        assertEquals("CANCELLED", row.status());
        assertFalse(row.proofPresent());
        assertEquals(0, executed.get());
    }

    @Test
    void sweepExpiresVeryOldPendingRowsAndScrubsSecrets() throws Exception {
        UUID admin = account(fixture.register("wcpm"));
        makeAdmin(admin, false);
        UUID session = session(admin, null, null);
        UUID id = submit("auth.mfa.verify", 1, "{\"purpose\":\"step_up\"}", admin, session, PROOF, null,
                "{\"code\":\"123456\"}", 400);

        stubProcessor().sweep();

        Row row = row(id);
        assertEquals("EXPIRED", row.status());
        assertFalse(row.secretPresent());
        assertFalse(row.proofPresent());
    }

    @Test
    void secretsReachTheExecutorButAreClearedFromTheRow() throws Exception {
        UUID admin = account(fixture.register("wcpn"));
        makeAdmin(admin, false);
        UUID session = session(admin, null, null);
        UUID id = submit("auth.mfa.verify", "{\"purpose\":\"step_up\"}", admin, session, PROOF, null,
                "{\"code\":\"123456\"}");

        stubProcessor().claimAndProcess();

        Row row = row(id);
        assertEquals("APPLIED", row.status());
        assertFalse(row.secretPresent(), "secret must not remain on the row");
        assertTrue(row.result().contains("123456"), "stub echoes what it received");
        // Audit rows never carry the secret.
        assertEquals(0, count("SELECT count(*) FROM admin_audit_events WHERE command_id = ? "
                + "AND after_state::text LIKE '%123456%' AND after_state::text NOT LIKE '%secretSeen%'", id));
    }

    @Test
    void unexpectedSecretFieldIsRejected() throws Exception {
        UUID admin = account(fixture.register("wcpo"));
        makeAdmin(admin, false);
        UUID session = session(admin, 5, null);
        UUID id = submit("capture.start", "{}", admin, session, PROOF, null, "{\"code\":\"1\"}");

        stubProcessor().claimAndProcess();

        assertEquals("invalid_payload", row(id).errorCode());
        assertEquals(0, executed.get());
    }

    // --- money: real domain service, idempotency and recovery ---

    @Test
    void moneyGiveChangesTheWalletOnceThroughTheDomainService() throws Exception {
        UUID admin = account(fixture.register("wcpp"));
        makeAdmin(admin, false);
        RegisteredPlayer targetPlayer = fixture.registerCompetitor("wcpq");
        UUID target = account(targetPlayer);
        long before = balance(target);
        UUID session = session(admin, 5, null);
        UUID id = submit("money.give", "{\"player\":\"" + targetPlayer.username() + "\",\"amount\":50}",
                admin, session, PROOF, "web test", null);

        moneyProcessor().claimAndProcess();

        Row row = row(id);
        assertEquals("APPLIED", row.status(), () -> "error: " + row.errorCode());
        assertEquals(before + 50, balance(target));
        assertEquals(1, count("SELECT count(*) FROM economy_settlements WHERE kind = 'ADMIN_CMD' AND external_id = ?",
                id.toString()));
        assertEquals(1, count("SELECT count(*) FROM admin_audit_events WHERE command_id = ? AND target_kind = 'account'", id));

        // Replaying the same settlement key (e.g. a duplicate dispatch) must not pay twice.
        AdminOperations ops = new AdminOperations(fixture.money(), fixture.accounts(), LOG);
        AdminOperations.MoneyResult replay = ops.change(AdminOperations.MoneyAction.GIVE, targetPlayer.minecraftUuid(),
                50, "web test", null, "x", id.toString());
        assertTrue(replay.success());
        assertTrue(replay.replayed());
        assertEquals(before + 50, balance(target));
    }

    @Test
    void moneyTakeBeyondBalanceIsRejected() throws Exception {
        UUID admin = account(fixture.register("wcpr"));
        makeAdmin(admin, false);
        RegisteredPlayer targetPlayer = fixture.registerCompetitor("wcps");
        UUID target = account(targetPlayer);
        long before = balance(target);
        UUID session = session(admin, 5, 5);
        UUID id = submit("money.take", "{\"player\":\"" + targetPlayer.username() + "\",\"amount\":"
                + (before + 1) + "}", admin, session, PROOF, "web test", null);

        moneyProcessor().claimAndProcess();

        assertEquals("REJECTED", row(id).status());
        assertEquals("insufficient_funds", row(id).errorCode());
        assertEquals(before, balance(target));
    }

    @Test
    void moneySetChecksTheExpectedBalance() throws Exception {
        UUID admin = account(fixture.register("wcpt"));
        makeAdmin(admin, false);
        RegisteredPlayer targetPlayer = fixture.registerCompetitor("wcpu");
        UUID target = account(targetPlayer);
        long before = balance(target);
        UUID session = session(admin, 5, 5);
        UUID stale = submit("money.set", "{\"player\":\"" + targetPlayer.username() + "\",\"amount\":7,"
                + "\"expectedBalance\":" + (before + 1) + "}", admin, session, PROOF, "web test", null);
        UUID fresh = submit("money.set", "{\"player\":\"" + targetPlayer.username() + "\",\"amount\":7,"
                + "\"expectedBalance\":" + before + "}", admin, session, PROOF, "web test", null);

        WebCommandProcessor processor = moneyProcessor();
        processor.claimAndProcess();
        processor.claimAndProcess();

        assertEquals("precondition_failed", row(stale).errorCode());
        assertEquals("APPLIED", row(fresh).status());
        assertEquals(7, balance(target));
    }

    @Test
    void recoveryReconcilesInterruptedCommandsWithoutRerunning() throws Exception {
        UUID admin = account(fixture.register("wcpv"));
        makeAdmin(admin, false);
        RegisteredPlayer targetPlayer = fixture.registerCompetitor("wcpw");
        UUID target = account(targetPlayer);
        UUID session = session(admin, 5, null);
        String payload = "{\"player\":\"" + targetPlayer.username() + "\",\"amount\":10}";

        // 1. money dispatched and committed, crash before the result was written.
        UUID committed = submit("money.give", payload, admin, session, PROOF, "r", null);
        AdminOperations ops = new AdminOperations(fixture.money(), fixture.accounts(), LOG);
        assertTrue(ops.change(AdminOperations.MoneyAction.GIVE, targetPlayer.minecraftUuid(), 10, "r", null, "x",
                committed.toString()).success());
        long afterCommit = balance(target);
        // 2. money dispatched, crash before the settlement committed.
        UUID lost = submit("money.give", payload, admin, session, PROOF, "r", null);
        // 3. non-money dispatched: outcome unknown.
        UUID other = submit("capture.start", "{}", admin, session, PROOF, null, null);
        // 4. claimed but never dispatched: the claim already cleared its proof, so it must not be
        //    re-queued (it could only be refused later). It finishes as EXPIRED, nothing changed.
        UUID undispatched = submit("capture.start", "{}", admin, session, PROOF, null, null);
        for (UUID id : List.of(committed, lost, other)) {
            sql("UPDATE web_commands SET status = 'PROCESSING', claimed_by = 'dead', claimed_at = now(), "
                    + "dispatched_at = now(), session_proof = NULL WHERE id = ?", id);
        }
        sql("UPDATE web_commands SET status = 'PROCESSING', claimed_by = 'dead', claimed_at = now(), "
                + "session_proof = NULL WHERE id = ?", undispatched);

        stubProcessor().recover();

        assertEquals("APPLIED", row(committed).status());
        assertTrue(row(committed).result().contains("recovered"));
        assertEquals("FAILED", row(lost).status());
        assertEquals("interrupted_not_applied", row(lost).errorCode());
        assertEquals("OUTCOME_UNKNOWN", row(other).status());
        assertEquals("EXPIRED", row(undispatched).status());
        assertEquals("interrupted_not_run", row(undispatched).errorCode());
        assertEquals(afterCommit, balance(target), "recovery must never re-run money");
        // Processing the queue afterwards finds nothing to run: no row was put back.
        assertFalse(stubProcessor().claimAndProcess());
        assertEquals(0, executed.get());
        assertEquals(4, count("SELECT count(*) FROM admin_audit_events WHERE command_id IN (?, ?, ?, ?)",
                committed, lost, other, undispatched));
    }

    @Test
    void finishIsFencedOnOwnership() throws Exception {
        UUID admin = account(fixture.register("wcpx"));
        makeAdmin(admin, false);
        UUID session = session(admin, 5, null);
        UUID id = submit("capture.start", "{}", admin, session, PROOF, null, null);
        // Another processor took the row over (e.g. after a lease steal) while this one was executing.
        WebCommandProcessor.Executor stealing = (command, spec, params, reason, actor, dispatch) -> {
            sql("UPDATE web_commands SET claimed_by = 'other' WHERE id = ?", command.id());
            return WebCommandProcessor.Outcome.applied(new JsonObject());
        };

        processor(stealing).claimAndProcess();

        assertEquals("PROCESSING", row(id).status(), "a fenced-out processor must not write the result");
        assertEquals(0, count("SELECT count(*) FROM admin_audit_events WHERE command_id = ?", id));
    }

    @Test
    void sha256HexIsLowercaseHex() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                WebCommandProcessor.sha256Hex(""));
        assertNotNull(catalog.find("money.give").orElse(null));
        assertNull(catalog.find("money.print").orElse(null));
    }
}
