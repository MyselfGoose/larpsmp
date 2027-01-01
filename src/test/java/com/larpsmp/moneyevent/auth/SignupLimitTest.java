package com.larpsmp.moneyevent.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.larpsmp.moneyevent.email.CapturingEmailSender;
import com.larpsmp.moneyevent.wallet.TestDatabaseSupport;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Each signup sends an email, so open signup must be bounded. */
class SignupLimitTest {

    private TestDatabaseSupport.Fixture fixture;
    private String tag;

    @BeforeEach
    void setUp() throws Exception {
        fixture = TestDatabaseSupport.open("SignupLimitTest");
        assumeTrue(fixture != null, "test database not available");
        tag = Integer.toHexString(UUID.randomUUID().hashCode());
    }

    @AfterEach
    void tearDown() throws Exception {
        if (fixture != null) {
            try (Connection connection = fixture.dataSource().getConnection();
                 PreparedStatement statement = connection.prepareStatement(
                         "DELETE FROM accounts WHERE username LIKE ?")) {
                statement.setString(1, "sl" + tag + "%");
                statement.executeUpdate();
            }
            fixture.close();
        }
    }

    private AuthService service(AuthConfig.SignupConfig config) {
        EmailChallengeService email = new EmailChallengeService(
                new EmailChallengeRepository(fixture.dataSource()), fixture.accounts(), new CapturingEmailSender(),
                new VerificationCodeHasher("pepper", 6), TestAuthFixtures.sampleEmailConfig(), true,
                Logger.getLogger("SignupLimitTest"));
        return new AuthService(fixture.accounts(), new PasswordHasher(),
                new AuthRateLimiter(new AuthConfig.RateLimitConfig(50, 300)), email, config,
                TestAuthFixtures.sampleMessages(), Logger.getLogger("SignupLimitTest"));
    }

    private AuthConfig.SignupConfig config(int perAddress, int maxUnverified, List<String> allow) {
        return new AuthConfig.SignupConfig(true, 8, 64, 3, 16, perAddress, maxUnverified, 24, allow);
    }

    private SignupResult signup(AuthService service, int n, String address) {
        return service.signup("sl" + tag + n, "sl" + tag + n + "@example.com", "password-" + n,
                UUID.randomUUID(), "P" + n, address);
    }

    @Test
    void oneAddressCannotSignUpBeyondItsDailyCap() {
        AuthService service = service(config(2, 1000, List.of()));
        assertInstanceOf(SignupResult.PendingVerification.class, signup(service, 1, "203.0.113.5"));
        assertInstanceOf(SignupResult.PendingVerification.class, signup(service, 2, "203.0.113.5"));
        assertInstanceOf(SignupResult.RateLimited.class, signup(service, 3, "203.0.113.5"));
        assertInstanceOf(SignupResult.PendingVerification.class, signup(service, 4, "203.0.113.6"));
    }

    @Test
    void theServerWideUnverifiedCapStopsNewSignups() throws Exception {
        int existing = fixture.accounts().countUnverified();
        AuthService service = service(config(100, existing + 2, List.of()));
        assertInstanceOf(SignupResult.PendingVerification.class, signup(service, 1, null));
        assertInstanceOf(SignupResult.PendingVerification.class, signup(service, 2, null));
        assertInstanceOf(SignupResult.RateLimited.class, signup(service, 3, null));
    }

    @Test
    void anAllowlistRestrictsWhoMaySignUp() {
        AuthService service = service(config(100, 1000, List.of("@example.com", "vip@other.org")));
        assertInstanceOf(SignupResult.PendingVerification.class, signup(service, 1, null));
        assertInstanceOf(SignupResult.ValidationError.class, service.signup(
                "sl" + tag + "9", "sl" + tag + "9@blocked.net", "password-9", UUID.randomUUID(), "P9", null));
    }

    @Test
    void allowlistMatchingIsExactForEmailsAndSuffixForDomains() {
        AuthConfig.SignupConfig open = config(1, 1, List.of());
        assertTrue(open.emailAllowed("anyone@anywhere.io"));
        AuthConfig.SignupConfig limited = config(1, 1, List.of("@school.edu", "Vip@Other.org"));
        assertTrue(limited.emailAllowed("kid@school.edu"));
        assertTrue(limited.emailAllowed("vip@other.org"));
        assertFalse(limited.emailAllowed("kid@notschool.edu.evil.com"));
        assertFalse(limited.emailAllowed("other@other.org"));
    }

    @Test
    void staleUnverifiedSignupsExpireButAttachedAccountsAreKept() throws Exception {
        AuthService service = service(config(100, 1000, List.of()));
        assertInstanceOf(SignupResult.PendingVerification.class, signup(service, 1, null));
        assertInstanceOf(SignupResult.PendingVerification.class, signup(service, 2, null));
        try (Connection connection = fixture.dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE accounts SET created_at = now() - interval '3 days' WHERE username LIKE ?")) {
            statement.setString(1, "sl" + tag + "%");
            statement.executeUpdate();
        }
        // Account 2 is a staff member: it must survive even though it is unverified and old.
        UUID keep = fixture.accounts().findByUsername("sl" + tag + "2").orElseThrow().id();
        try (Connection connection = fixture.dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO account_plugin_admins (account_id) VALUES (?)")) {
            statement.setObject(1, keep);
            statement.executeUpdate();
        }
        fixture.accounts().purgeStaleUnverified(24);
        assertTrue(fixture.accounts().findByUsername("sl" + tag + "1").isEmpty(), "plain stale signup removed");
        assertEquals(keep, fixture.accounts().findByUsername("sl" + tag + "2").orElseThrow().id());
        try (Connection connection = fixture.dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM account_plugin_admins WHERE account_id = ?")) {
            statement.setObject(1, keep);
            statement.executeUpdate();
        }
    }

    @Test
    void signingUpNeverStealsAProfileFromAVerifiedAccount() throws Exception {
        AuthService service = service(config(100, 1000, List.of()));
        UUID profile = UUID.randomUUID();
        assertInstanceOf(SignupResult.PendingVerification.class,
                service.signup("sl" + tag + "1", "sl" + tag + "1@example.com", "password-1", profile, "P1", null));
        Account owner = fixture.accounts().findByUsername("sl" + tag + "1").orElseThrow();

        // Still unverified (abandoned): the profile may move to a new signup.
        assertInstanceOf(SignupResult.PendingVerification.class,
                service.signup("sl" + tag + "2", "sl" + tag + "2@example.com", "password-2", profile, "P2", null));
        Account second = fixture.accounts().findByUsername("sl" + tag + "2").orElseThrow();
        assertEquals(second.id(), fixture.accounts().findIdentityByMinecraftUuid(profile).orElseThrow().accountId());

        // Once that account is verified, a third signup from the same profile is refused.
        fixture.accounts().markEmailVerified(second.id());
        assertInstanceOf(SignupResult.ValidationError.class,
                service.signup("sl" + tag + "3", "sl" + tag + "3@example.com", "password-3", profile, "P3", null));
        assertEquals(second.id(), fixture.accounts().findIdentityByMinecraftUuid(profile).orElseThrow().accountId(),
                "the verified account kept its binding");
        assertTrue(fixture.accounts().findByUsername("sl" + tag + "3").isEmpty(), "no account was created");
        assertFalse(owner.id().equals(second.id()));
    }
}
