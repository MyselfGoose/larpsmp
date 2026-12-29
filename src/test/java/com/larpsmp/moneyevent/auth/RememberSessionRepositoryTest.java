package com.larpsmp.moneyevent.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.larpsmp.moneyevent.db.DataSourceFactory;
import com.larpsmp.moneyevent.db.MigrationRunner;
import com.larpsmp.moneyevent.email.CapturingEmailSender;
import com.larpsmp.moneyevent.wallet.TestDatabaseSupport;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * DB-gated tests for remember-me persistence (PL-01 R3–R8, R12). Skips cleanly when Postgres
 * is unreachable.
 */
final class RememberSessionRepositoryTest {

    private HikariDataSource dataSource;
    private AccountRepository accounts;
    private RememberSessionRepository remember;
    private final List<UUID> seededUuids = new ArrayList<>();
    private final List<String> seededUsernames = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        AuthConfig.DatabaseConfig config = TestDatabaseSupport.resolveDatabaseConfig();
        assumeTrue(config != null, "No reachable Postgres for remember-me tests");
        dataSource = DataSourceFactory.create(config);
        new MigrationRunner(dataSource, Logger.getLogger("RememberSessionRepositoryTest")).migrate();
        accounts = new AccountRepository(dataSource);
        remember = new RememberSessionRepository(dataSource);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (dataSource == null) {
            return;
        }
        try (Connection connection = dataSource.getConnection()) {
            for (UUID uuid : seededUuids) {
                try (PreparedStatement ps = connection.prepareStatement(
                        "DELETE FROM account_minecraft_identities WHERE minecraft_uuid = ?")) {
                    ps.setObject(1, uuid);
                    ps.executeUpdate();
                }
            }
            for (String username : seededUsernames) {
                // auth_remember_sessions rows cascade-delete with the account.
                try (PreparedStatement ps = connection.prepareStatement(
                        "DELETE FROM accounts WHERE username = ?")) {
                    ps.setString(1, username);
                    ps.executeUpdate();
                }
            }
        } finally {
            dataSource.close();
        }
    }

    private UUID seedAccount() throws Exception {
        UUID minecraftUuid = UUID.randomUUID();
        String username = "rm_" + Long.toHexString(System.nanoTime()) + "_" + seededUsernames.size();
        accounts.createAccountWithIdentity(
                username, username + "@example.com", "test-hash", minecraftUuid, username);
        seededUuids.add(minecraftUuid);
        seededUsernames.add(username);
        return accounts.findByUsername(username).orElseThrow().id();
    }

    @Test
    void recordCreatesActiveSessionAndFindsIt() throws Exception {
        UUID accountId = seedAccount();
        UUID profile = UUID.randomUUID();

        remember.recordSession(accountId, profile);

        Optional<RememberSession> found = remember.findActiveByMinecraftUuid(profile);
        assertTrue(found.isPresent(), "active session should be found");
        assertEquals(accountId, found.get().accountId());
        assertEquals(profile, found.get().minecraftUuid());
        assertTrue(found.get().isActive());
    }

    @Test
    void recordAgainForSameProfileReplacesPrior() throws Exception {
        UUID accountId = seedAccount();
        UUID profile = UUID.randomUUID();

        remember.recordSession(accountId, profile);
        remember.recordSession(accountId, profile);

        assertEquals(1, activeCountForUuid(profile), "only one active row per profile");
        assertEquals(1, revokedCountForUuidWithReason(profile, RememberSessionRepository.REASON_REPLACED),
                "prior row revoked as 'replaced'");
    }

    @Test
    void loginFromNewProfileRevokesOtherProfiles() throws Exception {
        UUID accountId = seedAccount();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        remember.recordSession(accountId, first);
        remember.recordSession(accountId, second);

        assertFalse(remember.findActiveByMinecraftUuid(first).isPresent(),
                "old profile no longer auto-admits after portable rebind");
        assertTrue(remember.findActiveByMinecraftUuid(second).isPresent());
        assertEquals(1, activeCountForAccount(accountId), "only the newest profile stays active");
        assertEquals(1, revokedCountForUuidWithReason(first, RememberSessionRepository.REASON_REBIND));
    }

    @Test
    void logoutRevokesThisProfileOnly() throws Exception {
        UUID accountId = seedAccount();
        UUID profile = UUID.randomUUID();
        remember.recordSession(accountId, profile);

        boolean revoked = remember.revokeForProfile(
                accountId, profile, RememberSessionRepository.REASON_LOGOUT);

        assertTrue(revoked);
        assertFalse(remember.findActiveByMinecraftUuid(profile).isPresent(),
                "auto-admit must fail after /logout");
    }

    @Test
    void revokeAllForAccountClearsEveryActiveSession() throws Exception {
        UUID accountId = seedAccount();
        UUID otherAccount = seedAccount();
        UUID profile = UUID.randomUUID();
        UUID otherProfile = UUID.randomUUID();
        remember.recordSession(accountId, profile);
        remember.recordSession(otherAccount, otherProfile);

        int revoked = remember.revokeAllForAccount(accountId, RememberSessionRepository.REASON_ADMIN);

        assertEquals(1, revoked);
        assertEquals(0, activeCountForAccount(accountId));
        assertEquals(1, activeCountForAccount(otherAccount), "other accounts untouched");
    }

    @Test
    void touchLastUsedMovesTimestampForward() throws Exception {
        UUID accountId = seedAccount();
        UUID profile = UUID.randomUUID();
        remember.recordSession(accountId, profile);
        UUID sessionId = remember.findActiveByMinecraftUuid(profile).orElseThrow().id();

        // Backdate, then touch, and confirm it advanced.
        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(
                     "UPDATE auth_remember_sessions SET last_used_at = NOW() - INTERVAL '1 hour' WHERE id = ?")) {
            ps.setObject(1, sessionId);
            ps.executeUpdate();
        }
        remember.touchLastUsed(sessionId);

        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT last_used_at > NOW() - INTERVAL '1 minute' AS recent "
                             + "FROM auth_remember_sessions WHERE id = ?")) {
            ps.setObject(1, sessionId);
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertTrue(rs.getBoolean("recent"), "last_used_at should be refreshed to ~now");
            }
        }
    }

    @Test
    void tableHasNoPasswordOrEmailColumns() throws Exception {
        List<String> columns = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT column_name FROM information_schema.columns "
                             + "WHERE table_name = 'auth_remember_sessions'")) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    columns.add(rs.getString("column_name").toLowerCase());
                }
            }
        }
        assertFalse(columns.isEmpty(), "table must exist");
        for (String column : columns) {
            assertFalse(column.contains("password"), "no password columns: " + column);
            assertFalse(column.contains("email"), "no email columns: " + column);
            assertFalse(column.contains("hash"), "no hash columns: " + column);
        }
    }

    @Test
    void passwordResetRevokesAllRememberedSessions() throws Exception {
        UUID accountId = seedAccount();
        UUID profile = UUID.randomUUID();
        remember.recordSession(accountId, profile);

        AuthService authService = buildAuthService();
        ResetPasswordResult result = authService.resetPassword(accountId, "newpassword123", "newpassword123");

        assertInstanceOf(ResetPasswordResult.Success.class, result);
        assertFalse(remember.findActiveByMinecraftUuid(profile).isPresent(),
                "password reset ends remembered trust");
    }

    private AuthService buildAuthService() {
        AccountRepository accountRepository = new AccountRepository(dataSource);
        EmailChallengeRepository challengeRepository = new EmailChallengeRepository(dataSource);
        EmailChallengeService emailChallengeService = new EmailChallengeService(
                challengeRepository,
                accountRepository,
                new CapturingEmailSender(),
                new VerificationCodeHasher("remember-test-pepper", 6),
                new AuthConfig.EmailConfig(6, 600, 0, 5),
                true,
                Logger.getLogger("RememberSessionRepositoryTest"));
        return new AuthService(
                accountRepository,
                new PasswordHasher(),
                new AuthRateLimiter(new AuthConfig.RateLimitConfig(20, 300)),
                emailChallengeService,
                new AuthConfig.SignupConfig(true, 8, 64, 3, 16),
                TestAuthFixtures.sampleMessages(),
                remember,
                Logger.getLogger("RememberSessionRepositoryTest"));
    }

    private int activeCountForUuid(UUID profile) throws Exception {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT COUNT(*) FROM auth_remember_sessions "
                             + "WHERE minecraft_uuid = ? AND revoked_at IS NULL")) {
            ps.setObject(1, profile);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private int activeCountForAccount(UUID accountId) throws Exception {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT COUNT(*) FROM auth_remember_sessions "
                             + "WHERE account_id = ? AND revoked_at IS NULL")) {
            ps.setObject(1, accountId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private int revokedCountForUuidWithReason(UUID profile, String reason) throws Exception {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT COUNT(*) FROM auth_remember_sessions "
                             + "WHERE minecraft_uuid = ? AND revoke_reason = ?")) {
            ps.setObject(1, profile);
            ps.setString(2, reason);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }
}
