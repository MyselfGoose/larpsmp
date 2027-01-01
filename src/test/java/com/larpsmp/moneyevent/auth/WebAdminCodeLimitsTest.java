package com.larpsmp.moneyevent.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.larpsmp.moneyevent.email.CapturingEmailSender;
import com.larpsmp.moneyevent.wallet.TestDatabaseSupport;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Admin web codes: cooldown and hourly cap count every code sent, including used-up ones. */
final class WebAdminCodeLimitsTest {

    private TestDatabaseSupport.Fixture fixture;
    private final CapturingEmailSender sender = new CapturingEmailSender();
    private Account account;
    private UUID webSession;

    @BeforeEach
    void setUp() throws Exception {
        fixture = TestDatabaseSupport.open("WebAdminCodeLimitsTest");
        assumeTrue(fixture != null, "test database not available");
        TestDatabaseSupport.RegisteredPlayer player = fixture.register("wacl" + (System.nanoTime() % 100_000));
        account = fixture.accounts().findById(fixture.accountId(player)).orElseThrow();
        webSession = UUID.randomUUID();
        sql("""
                INSERT INTO web_sessions (id, account_id, token_hash, command_verifier, idle_expires_at, absolute_expires_at)
                VALUES (?, ?, ?, 'v', now() + interval '1 hour', now() + interval '1 day')
                """, webSession, account.id(), "hash-" + webSession);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (fixture == null) {
            return;
        }
        sql("DELETE FROM auth_email_challenges WHERE account_id = ?", account.id());
        sql("DELETE FROM web_sessions WHERE account_id = ?", account.id());
        fixture.close();
    }

    private EmailChallengeService service(int cooldownSeconds) {
        return new EmailChallengeService(new EmailChallengeRepository(fixture.dataSource()), fixture.accounts(),
                sender, new VerificationCodeHasher("test-pepper", 6),
                new AuthConfig.EmailConfig(6, 600, cooldownSeconds, 5), true, Logger.getLogger("test"));
    }

    private void sql(String query, Object... args) throws Exception {
        try (Connection c = fixture.dataSource().getConnection(); PreparedStatement s = c.prepareStatement(query)) {
            for (int i = 0; i < args.length; i++) {
                s.setObject(i + 1, args[i]);
            }
            s.executeUpdate();
        }
    }

    @Test
    void aCodeUsedUpByWrongGuessesStillHoldsTheCooldown() throws Exception {
        EmailChallengeService codes = service(60);
        assertInstanceOf(EmailChallengeService.IssueResult.Sent.class, codes.issueForWebSession(account, webSession));
        // Burn it the way five wrong guesses would.
        sql("UPDATE auth_email_challenges SET attempt_count = max_attempts, consumed_at = now() WHERE account_id = ?",
                account.id());
        EmailChallengeService.IssueResult again = codes.issueForWebSession(account, webSession);
        assertInstanceOf(EmailChallengeService.IssueResult.Cooldown.class, again);
        assertEquals(1, sender.messages().size(), "no second email inside the cooldown");
    }

    @Test
    void atMostSixCodesPerHour() throws Exception {
        EmailChallengeService codes = service(0);
        for (int i = 0; i < EmailChallengeService.MAX_WEB_CODES_PER_HOUR; i++) {
            assertInstanceOf(EmailChallengeService.IssueResult.Sent.class, codes.issueForWebSession(account, webSession),
                    "code " + (i + 1));
        }
        EmailChallengeService.IssueResult capped = codes.issueForWebSession(account, webSession);
        EmailChallengeService.IssueResult.Cooldown cooldown =
                assertInstanceOf(EmailChallengeService.IssueResult.Cooldown.class, capped);
        assertTrue(cooldown.retryAfterSeconds() > 0 && cooldown.retryAfterSeconds() <= 3600);
        assertEquals(EmailChallengeService.MAX_WEB_CODES_PER_HOUR, sender.messages().size());
    }

    @Test
    void inGameRecoveryCodesAreCappedPerAccountAndPurpose() throws Exception {
        EmailChallengeService codes = service(0);
        for (int i = 0; i < EmailChallengeService.MAX_CODES_PER_HOUR; i++) {
            assertInstanceOf(EmailChallengeService.IssueResult.Sent.class,
                    codes.issueAndSend(account, EmailChallengePurpose.PASSWORD_RESET), "code " + (i + 1));
        }
        assertInstanceOf(EmailChallengeService.IssueResult.Cooldown.class,
                codes.issueAndSend(account, EmailChallengePurpose.PASSWORD_RESET));
        assertEquals(EmailChallengeService.MAX_CODES_PER_HOUR, sender.messages().size());
        // Another purpose has its own budget.
        assertInstanceOf(EmailChallengeService.IssueResult.Sent.class,
                codes.issueAndSend(account, EmailChallengePurpose.USERNAME_RECOVERY));
    }

    @Test
    void anInGameCodeUsedUpByWrongGuessesStillHoldsTheCooldown() throws Exception {
        EmailChallengeService codes = service(60);
        assertInstanceOf(EmailChallengeService.IssueResult.Sent.class,
                codes.issueAndSend(account, EmailChallengePurpose.PASSWORD_RESET));
        sql("UPDATE auth_email_challenges SET attempt_count = max_attempts, consumed_at = now() WHERE account_id = ?",
                account.id());
        assertInstanceOf(EmailChallengeService.IssueResult.Cooldown.class,
                codes.issueAndSend(account, EmailChallengePurpose.PASSWORD_RESET));
        assertEquals(1, sender.messages().size());
    }
}
