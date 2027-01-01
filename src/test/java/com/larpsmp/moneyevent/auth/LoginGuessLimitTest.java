package com.larpsmp.moneyevent.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.larpsmp.moneyevent.wallet.TestDatabaseSupport;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The server is offline-mode, so a guesser changes launcher name for a new profile: limits must not key on it. */
class LoginGuessLimitTest {

    private static final String PASSWORD = "correct-horse-battery";
    private TestDatabaseSupport.Fixture fixture;
    private AccountLoginFailureRepository failures;
    private Account account;

    @BeforeEach
    void setUp() throws Exception {
        fixture = TestDatabaseSupport.open("LoginGuessLimitTest");
        assumeTrue(fixture != null, "test database not available");
        failures = new AccountLoginFailureRepository(fixture.dataSource());
        String name = "guess_" + Integer.toHexString(UUID.randomUUID().hashCode());
        account = fixture.accounts().createAccountWithIdentity(name, name + "@example.com",
                new PasswordHasher().hash(PASSWORD), UUID.randomUUID(), name);
        fixture.accounts().markEmailVerified(account.id());
    }

    @AfterEach
    void tearDown() throws Exception {
        if (fixture != null) {
            failures.clear(account.id());
            fixture.close();
        }
    }

    private AuthService service(AuthRateLimiter limiter) {
        EmailChallengeService email = new EmailChallengeService(
                new EmailChallengeRepository(fixture.dataSource()), fixture.accounts(), null,
                new VerificationCodeHasher("pepper", 6), new AuthConfig.EmailConfig(6, 600, 0, 5), false,
                Logger.getLogger("LoginGuessLimitTest"));
        return new AuthService(fixture.accounts(), new PasswordHasher(), limiter, email,
                new AuthConfig.SignupConfig(true, 8, 64, 3, 16), TestAuthFixtures.sampleMessages(),
                Logger.getLogger("LoginGuessLimitTest"));
    }

    private AuthRateLimiter limiter(int accountFailures, int addressFailures) {
        AuthRateLimiter limiter = new AuthRateLimiter(new AuthConfig.RateLimitConfig(
                50, 300, accountFailures, 3600, addressFailures, 900, 16));
        limiter.setAccountFailureStore(failures);
        return limiter;
    }

    @Test
    void changingProfileDoesNotResetTheGuessesAgainstOneAccount() {
        AuthService service = service(limiter(3, 1000));
        for (int i = 0; i < 3; i++) {
            assertInstanceOf(LoginResult.InvalidCredentials.class,
                    service.login(account.username(), "wrong-" + i, UUID.randomUUID(), "Guesser" + i, "203.0.113." + i));
        }
        // A brand-new profile and address now gets nowhere, even with the right password.
        assertInstanceOf(LoginResult.RateLimited.class,
                service.login(account.username(), PASSWORD, UUID.randomUUID(), "Fresh", "198.51.100.9"));
    }

    @Test
    void theAccountCounterSurvivesARestart() throws Exception {
        AuthService before = service(limiter(3, 1000));
        for (int i = 0; i < 3; i++) {
            before.login(account.username(), "wrong-" + i, UUID.randomUUID(), "G" + i, null);
        }
        assertEquals(3, failures.countSince(account.id(), 3600));
        // A new service and limiter (as after a server restart) still see them.
        assertInstanceOf(LoginResult.RateLimited.class,
                service(limiter(3, 1000)).login(account.username(), PASSWORD, UUID.randomUUID(), "Again", null));
    }

    @Test
    void oneAddressCannotSprayGuessesAcrossProfilesAndAccounts() {
        AuthService service = service(limiter(100, 2));
        service.login("nobody-1", "x", UUID.randomUUID(), "A", "192.0.2.7");
        service.login("nobody-2", "x", UUID.randomUUID(), "B", "192.0.2.7");
        assertInstanceOf(LoginResult.RateLimited.class,
                service.login(account.username(), PASSWORD, UUID.randomUUID(), "C", "192.0.2.7"));
        // Another address is unaffected.
        assertInstanceOf(LoginResult.Success.class,
                service.login(account.username(), PASSWORD, UUID.randomUUID(), "D", "192.0.2.8"));
    }

    @Test
    void unknownIdentifiersAreLimitedTooSoNoGuessIsFree() {
        AuthService service = service(limiter(3, 1000));
        for (int i = 0; i < 3; i++) {
            service.login("ghost-account", "x" + i, UUID.randomUUID(), "G" + i, null);
        }
        assertInstanceOf(LoginResult.RateLimited.class,
                service.login("ghost-account", "x", UUID.randomUUID(), "G9", null));
    }

    @Test
    void aSuccessfulLoginClearsTheCounter() throws Exception {
        AuthService service = service(limiter(5, 1000));
        service.login(account.username(), "wrong", UUID.randomUUID(), "G1", null);
        service.login(account.username(), "wrong", UUID.randomUUID(), "G2", null);
        assertEquals(2, failures.countSince(account.id(), 3600));
        assertInstanceOf(LoginResult.Success.class,
                service.login(account.username(), PASSWORD, UUID.randomUUID(), "Owner", null));
        assertEquals(0, failures.countSince(account.id(), 3600));
    }
}
