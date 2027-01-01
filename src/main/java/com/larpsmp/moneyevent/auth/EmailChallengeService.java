package com.larpsmp.moneyevent.auth;

import com.larpsmp.moneyevent.email.EmailMessage;
import com.larpsmp.moneyevent.email.EmailSendException;
import com.larpsmp.moneyevent.email.EmailSender;
import com.larpsmp.moneyevent.email.EmailTemplates;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Issues, delivers, and verifies one-time email codes.
 */
public final class EmailChallengeService {

    public sealed interface IssueResult {
        record Sent(String maskedEmail) implements IssueResult {
        }

        record Cooldown(long retryAfterSeconds) implements IssueResult {
        }

        record EmailUnavailable() implements IssueResult {
        }

        record InternalError() implements IssueResult {
        }
    }

    public sealed interface VerifyResult {
        record Success(Account account) implements VerifyResult {
        }

        record InvalidCode() implements VerifyResult {
        }

        record Expired() implements VerifyResult {
        }

        record AttemptsExhausted() implements VerifyResult {
        }

        record NoChallenge() implements VerifyResult {
        }

        record InternalError() implements VerifyResult {
        }
    }

    private final EmailChallengeRepository challengeRepository;
    private final AccountRepository accountRepository;
    private final EmailSender emailSender;
    private final VerificationCodeHasher codeHasher;
    private final AuthConfig.EmailConfig emailConfig;
    private final boolean emailConfigured;
    private final Logger logger;

    public EmailChallengeService(
            EmailChallengeRepository challengeRepository,
            AccountRepository accountRepository,
            EmailSender emailSender,
            VerificationCodeHasher codeHasher,
            AuthConfig.EmailConfig emailConfig,
            boolean emailConfigured,
            Logger logger
    ) {
        this.challengeRepository = challengeRepository;
        this.accountRepository = accountRepository;
        this.emailSender = emailSender;
        this.codeHasher = Objects.requireNonNull(codeHasher, "codeHasher");
        this.emailConfig = Objects.requireNonNull(emailConfig, "emailConfig");
        this.emailConfigured = emailConfigured;
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    public boolean isEmailConfigured() {
        return emailConfigured && emailSender != null;
    }

    public IssueResult issueAndSend(Account account, EmailChallengePurpose purpose) {
        if (!isEmailConfigured()) {
            return new IssueResult.EmailUnavailable();
        }

        try {
            Instant now = Instant.now();
            // Cooldown and hourly cap look at EVERY code sent for this account and purpose, including ones
            // used up by wrong guesses: otherwise exhausting a code would allow an immediate new one (more
            // guesses), and the in-game flow could be used to mail-bomb an address.
            EmailChallengeRepository.IssueStats stats = challengeRepository.issueStats(account.id(), purpose);
            if (stats.lastSentAt() != null) {
                long sinceSent = Duration.between(stats.lastSentAt(), now).getSeconds();
                long cooldown = emailConfig.resendCooldownSeconds();
                if (sinceSent < cooldown) {
                    return new IssueResult.Cooldown(cooldown - sinceSent);
                }
            }
            if (stats.sentLastHour() >= MAX_CODES_PER_HOUR && stats.oldestInLastHour() != null) {
                long wait = Duration.between(now, stats.oldestInLastHour().plus(Duration.ofHours(1))).getSeconds();
                return new IssueResult.Cooldown(Math.max(1, wait));
            }

            String code = codeHasher.generateCode();
            String codeHash = codeHasher.hash(code);
            Instant expiresAt = now.plusSeconds(emailConfig.codeTtlSeconds());

            challengeRepository.invalidateActive(account.id(), purpose);
            challengeRepository.create(
                    account.id(),
                    purpose,
                    codeHash,
                    expiresAt,
                    emailConfig.maxVerifyAttempts()
            );

            int ttlMinutes = Math.max(1, (int) Math.ceil(emailConfig.codeTtlSeconds() / 60.0));
            EmailMessage message = EmailTemplates.verificationCode(account.email(), purpose, code, ttlMinutes);
            emailSender.send(message);
            return new IssueResult.Sent(EmailTemplates.maskEmail(account.email()));
        } catch (EmailSendException exception) {
            logger.log(Level.WARNING, "Failed to send auth email for account " + account.id(), exception);
            return new IssueResult.EmailUnavailable();
        } catch (SQLException | RuntimeException exception) {
            logger.log(Level.SEVERE, "Failed to issue email challenge for account " + account.id(), exception);
            return new IssueResult.InternalError();
        }
    }

    /**
     * Re-sends using the same active challenge when still valid; otherwise issues a new one.
     */
    public IssueResult resend(Account account, EmailChallengePurpose purpose) {
        if (!isEmailConfigured()) {
            return new IssueResult.EmailUnavailable();
        }

        try {
            Instant now = Instant.now();
            Optional<EmailChallenge> existing = challengeRepository.findLatestActive(account.id(), purpose);
            if (existing.isPresent()) {
                EmailChallenge challenge = existing.get();
                Duration sinceSent = Duration.between(challenge.lastSentAt(), now);
                long cooldown = emailConfig.resendCooldownSeconds();
                if (sinceSent.getSeconds() < cooldown) {
                    return new IssueResult.Cooldown(cooldown - sinceSent.getSeconds());
                }
                if (!challenge.isExpired(now) && !challenge.attemptsExhausted()) {
                    // Cannot resend the same plaintext code (only the hash is stored) — issue a fresh code.
                    return issueAndSend(account, purpose);
                }
            }
            return issueAndSend(account, purpose);
        } catch (SQLException | RuntimeException exception) {
            logger.log(Level.SEVERE, "Failed to resend email challenge for account " + account.id(), exception);
            return new IssueResult.InternalError();
        }
    }

    /**
     * Issue an admin elevation code bound to one web session. Only WEB_ADMIN_MFA challenges of the
     * account are replaced; in-game sign-up and reset codes stay valid.
     */
    /** At most this many codes per account and purpose per hour (each with a few attempts). */
    static final int MAX_CODES_PER_HOUR = 6;
    static final int MAX_WEB_CODES_PER_HOUR = MAX_CODES_PER_HOUR;

    public IssueResult issueForWebSession(Account account, UUID webSessionId) {
        if (!isEmailConfigured()) {
            return new IssueResult.EmailUnavailable();
        }
        try {
            Instant now = Instant.now();
            // Cooldown and hourly cap look at EVERY code sent, including ones used up by wrong
            // guesses: otherwise exhausting a code would allow an immediate new one (more guesses).
            EmailChallengeRepository.IssueStats stats =
                    challengeRepository.issueStats(account.id(), EmailChallengePurpose.WEB_ADMIN_MFA);
            if (stats.lastSentAt() != null) {
                long sinceSent = Duration.between(stats.lastSentAt(), now).getSeconds();
                long cooldown = emailConfig.resendCooldownSeconds();
                if (sinceSent < cooldown) {
                    return new IssueResult.Cooldown(cooldown - sinceSent);
                }
            }
            if (stats.sentLastHour() >= MAX_WEB_CODES_PER_HOUR && stats.oldestInLastHour() != null) {
                long wait = Duration.between(now, stats.oldestInLastHour().plus(Duration.ofHours(1))).getSeconds();
                return new IssueResult.Cooldown(Math.max(1, wait));
            }
            String code = codeHasher.generateCode();
            challengeRepository.invalidateActive(account.id(), EmailChallengePurpose.WEB_ADMIN_MFA);
            challengeRepository.createForWebSession(
                    account.id(),
                    webSessionId,
                    codeHasher.hash(code),
                    now.plusSeconds(emailConfig.codeTtlSeconds()),
                    emailConfig.maxVerifyAttempts());
            int ttlMinutes = Math.max(1, (int) Math.ceil(emailConfig.codeTtlSeconds() / 60.0));
            emailSender.send(EmailTemplates.verificationCode(
                    account.email(), EmailChallengePurpose.WEB_ADMIN_MFA, code, ttlMinutes));
            return new IssueResult.Sent(EmailTemplates.maskEmail(account.email()));
        } catch (EmailSendException exception) {
            logger.log(Level.WARNING, "Failed to send admin code for account " + account.id(), exception);
            return new IssueResult.EmailUnavailable();
        } catch (SQLException | RuntimeException exception) {
            logger.log(Level.SEVERE, "Failed to issue admin code for account " + account.id(), exception);
            return new IssueResult.InternalError();
        }
    }

    public int codeTtlSeconds() {
        return emailConfig.codeTtlSeconds();
    }

    /** Remaining attempts after a failed verify, for the web form. */
    public sealed interface WebVerifyResult {
        record Success() implements WebVerifyResult {
        }

        record InvalidCode(int attemptsRemaining) implements WebVerifyResult {
        }

        record Expired() implements WebVerifyResult {
        }

        record AttemptsExhausted() implements WebVerifyResult {
        }

        record NoChallenge() implements WebVerifyResult {
        }

        record InternalError() implements WebVerifyResult {
        }
    }

    /** Verify an admin code; succeeds only for the same account and web session it was issued to. */
    public WebVerifyResult verifyForWebSession(UUID accountId, UUID webSessionId, String rawCode) {
        try {
            Optional<EmailChallenge> challengeOpt =
                    challengeRepository.findLatestActiveForWebSession(accountId, webSessionId);
            if (challengeOpt.isEmpty()) {
                return new WebVerifyResult.NoChallenge();
            }
            EmailChallenge challenge = challengeOpt.get();
            if (challenge.isExpired(Instant.now())) {
                challengeRepository.markConsumed(challenge.id());
                return new WebVerifyResult.Expired();
            }
            if (challenge.attemptsExhausted()) {
                return new WebVerifyResult.AttemptsExhausted();
            }
            String code = rawCode == null ? "" : rawCode.trim();
            if (code.isEmpty() || !codeHasher.matches(code, challenge.codeHash())) {
                challengeRepository.incrementAttempts(challenge.id());
                int remaining = challenge.maxAttempts() - challenge.attemptCount() - 1;
                if (remaining <= 0) {
                    challengeRepository.markConsumed(challenge.id());
                    return new WebVerifyResult.AttemptsExhausted();
                }
                return new WebVerifyResult.InvalidCode(remaining);
            }
            challengeRepository.markConsumed(challenge.id());
            return new WebVerifyResult.Success();
        } catch (SQLException | RuntimeException exception) {
            logger.log(Level.SEVERE, "Failed to verify admin code for account " + accountId, exception);
            return new WebVerifyResult.InternalError();
        }
    }

    public VerifyResult verify(UUID accountId, EmailChallengePurpose purpose, String rawCode) {
        if (rawCode == null || rawCode.isBlank()) {
            return new VerifyResult.InvalidCode();
        }

        try {
            Optional<EmailChallenge> challengeOpt = challengeRepository.findLatestActive(accountId, purpose);
            if (challengeOpt.isEmpty()) {
                return new VerifyResult.NoChallenge();
            }

            EmailChallenge challenge = challengeOpt.get();
            Instant now = Instant.now();
            if (challenge.isExpired(now)) {
                challengeRepository.markConsumed(challenge.id());
                return new VerifyResult.Expired();
            }
            if (challenge.attemptsExhausted()) {
                return new VerifyResult.AttemptsExhausted();
            }

            if (!codeHasher.matches(rawCode.trim(), challenge.codeHash())) {
                challengeRepository.incrementAttempts(challenge.id());
                EmailChallenge after = challengeRepository.findLatestActive(accountId, purpose).orElse(challenge);
                if (after.attemptsExhausted()) {
                    return new VerifyResult.AttemptsExhausted();
                }
                return new VerifyResult.InvalidCode();
            }

            challengeRepository.markConsumed(challenge.id());
            Optional<Account> account = accountRepository.findById(accountId);
            if (account.isEmpty()) {
                return new VerifyResult.InternalError();
            }
            return new VerifyResult.Success(account.get());
        } catch (SQLException | RuntimeException exception) {
            logger.log(Level.SEVERE, "Failed to verify email challenge for account " + accountId, exception);
            return new VerifyResult.InternalError();
        }
    }
}
