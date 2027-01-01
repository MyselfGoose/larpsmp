package com.larpsmp.moneyevent.webqueue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.larpsmp.moneyevent.admin.AdminOperations;
import com.larpsmp.moneyevent.auction.AuctionService;
import com.larpsmp.moneyevent.auth.Account;
import com.larpsmp.moneyevent.auth.AccountRepository;
import com.larpsmp.moneyevent.auth.EmailChallengeService;
import com.larpsmp.moneyevent.auth.RememberSessionRepository;
import com.larpsmp.moneyevent.auth.WebSessionRepository;
import com.larpsmp.moneyevent.team.Team;
import com.larpsmp.moneyevent.team.TeamService;
import com.larpsmp.moneyevent.wallet.MoneyService;
import com.larpsmp.moneyevent.wallet.WalletAccount;
import com.larpsmp.moneyevent.webqueue.WebCommandCatalog.CommandSpec;
import com.larpsmp.moneyevent.webqueue.WebCommandProcessor.Actor;
import com.larpsmp.moneyevent.webqueue.WebCommandProcessor.Claimed;
import com.larpsmp.moneyevent.webqueue.WebCommandProcessor.Dispatch;
import com.larpsmp.moneyevent.webqueue.WebCommandProcessor.Outcome;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.logging.Logger;
import org.jetbrains.annotations.Nullable;

/**
 * Executes web commands. The generic path runs the very same {@code /larp} controller the in-game
 * command uses, with a {@link WebActorSource}; the outcome is what that controller reported.
 * Dedicated handlers cover operations with no in-game command (MFA, schedule, cutoff, captain rep)
 * or that need a settlement key (money).
 */
public final class WebCommandHandlers implements WebCommandProcessor.Executor {

    /** Runs {@code /larp <args>} on the main thread. */
    public interface LarpCommand {
        void run(WebActorSource source, String[] args);
    }

    private final LarpCommand larp;
    private final AdminOperations adminOperations;
    private final MoneyService money;
    private final AccountRepository accounts;
    private final @Nullable EmailChallengeService email;
    private final WebSessionRepository webSessions;
    private final @Nullable RememberSessionRepository rememberSessions;
    private final TeamService teams;
    private final AuctionService auctions;
    private final CompetitionService competition;
    private final com.larpsmp.moneyevent.policy.PolicyService policy;
    /** (accountId, message) → kick the player if online. Called on the main thread. */
    private final BiConsumer<UUID, String> kicker;
    private final Logger logger;

    public WebCommandHandlers(LarpCommand larp, AdminOperations adminOperations, MoneyService money,
                              AccountRepository accounts, @Nullable EmailChallengeService email,
                              WebSessionRepository webSessions, @Nullable RememberSessionRepository rememberSessions,
                              TeamService teams, AuctionService auctions, CompetitionService competition,
                              BiConsumer<UUID, String> kicker, Logger logger) {
        this(larp, adminOperations, money, accounts, email, webSessions, rememberSessions, teams, auctions,
                competition, kicker, logger, com.larpsmp.moneyevent.policy.PolicyService.defaults());
    }

    public WebCommandHandlers(LarpCommand larp, AdminOperations adminOperations, MoneyService money,
                              AccountRepository accounts, @Nullable EmailChallengeService email,
                              WebSessionRepository webSessions, @Nullable RememberSessionRepository rememberSessions,
                              TeamService teams, AuctionService auctions, CompetitionService competition,
                              BiConsumer<UUID, String> kicker, Logger logger,
                              com.larpsmp.moneyevent.policy.PolicyService policy) {
        this.larp = larp;
        this.adminOperations = adminOperations;
        this.money = money;
        this.accounts = accounts;
        this.email = email;
        this.webSessions = webSessions;
        this.rememberSessions = rememberSessions;
        this.teams = teams;
        this.auctions = auctions;
        this.competition = competition;
        this.policy = policy;
        this.kicker = kicker;
        this.logger = logger;
    }

    @Override
    public Outcome execute(Claimed command, CommandSpec spec, Map<String, Object> params,
                           @Nullable String reason, Actor actor, Dispatch dispatch) throws Exception {
        if (spec.isLarpArgs()) {
            return runLarp(spec, params, actor, dispatch);
        }
        return switch (spec.handler()) {
            case "money" -> money(command, spec, params, reason, actor, dispatch);
            case "mfa_request" -> mfaRequest(params, actor);
            case "mfa_verify" -> mfaVerify(command, actor);
            case "self_revoke_all" -> selfRevokeAll(actor, dispatch);
            case "sessions_revoke" -> sessionsRevoke(params, actor, dispatch);
            case "captain_auction_rep" -> captainAuctionRep(params, actor, dispatch);
            case "schedule_upsert" -> scheduleUpsert(params);
            case "schedule_delete" -> scheduleDelete(params);
            case "competition_timezone" -> timezone(params);
            case "cutoff_set" -> cutoffSet(params);
            case "cutoff_now" -> cutoffNow(actor);
            case "results_publish" -> resultsPublish(params);
            case "policy_set" -> policySet(params, actor);
            default -> Outcome.rejected("unsupported_command", "No handler for " + spec.type());
        };
    }

    // --- generic /larp path ---

    private Outcome runLarp(CommandSpec spec, Map<String, Object> params, Actor actor, Dispatch dispatch)
            throws Exception {
        String[] args = WebCommandCatalog.buildLarpArgs(spec, params);
        WebActorSource source = actor.source();
        Boolean ran = dispatch.onMain(() -> {
            larp.run(source, args);
            return Boolean.TRUE;
        });
        if (ran == null) {
            return Outcome.rejected("expired", "Not run: deadline passed.");
        }
        JsonObject result = new JsonObject();
        result.add("messages", messagesJson(source));
        if (source.hasError()) {
            return new Outcome("REJECTED", "game_rejected", source.firstErrorOr("The game rejected the command."),
                    result, null, null, true);
        }
        if (source.capturedMessages().isEmpty()) {
            return new Outcome("OUTCOME_UNKNOWN", "no_response",
                    "The game gave no response. Check the live state.", result, null, null, true);
        }
        return Outcome.applied(result);
    }

    static JsonArray messagesJson(WebActorSource source) {
        JsonArray messages = new JsonArray();
        for (WebActorSource.CapturedMessage message : source.capturedMessages()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("kind", message.kind().name());
            entry.addProperty("text", message.text());
            messages.add(entry);
        }
        return messages;
    }

    // --- money (settlement-keyed) ---

    private Outcome money(Claimed command, CommandSpec spec, Map<String, Object> params, @Nullable String reason,
                          Actor actor, Dispatch dispatch) throws Exception {
        String username = (String) params.get("player");
        long amount = (Long) params.get("amount");
        Optional<Account> target = accounts.findByUsernameIgnoreCase(username);
        if (target.isEmpty()) {
            return Outcome.rejected("target_not_found", "No LarpSMP account named '" + username + "'.");
        }
        Optional<UUID> targetMc = adminOperations.minecraftUuidOf(target.get().id());
        if (targetMc.isEmpty()) {
            return Outcome.rejected("target_not_found", "'" + target.get().username() + "' has not joined the server yet (no wallet).");
        }
        UUID actorMc = adminOperations.minecraftUuidOf(actor.accountId()).orElse(null);
        AdminOperations.MoneyAction action = switch (spec.type()) {
            case "money.give" -> AdminOperations.MoneyAction.GIVE;
            case "money.take" -> AdminOperations.MoneyAction.TAKE;
            default -> AdminOperations.MoneyAction.SET;
        };
        Long expected = (Long) params.get("expectedBalance");
        UUID targetAccountId = target.get().id();
        String settlementKey = command.id().toString();
        record Applied(@Nullable AdminOperations.MoneyResult result, @Nullable Long current) {
        }
        Applied applied = dispatch.onMain(() -> {
            // Check-then-change must be atomic: MoneyService's methods synchronize on the service,
            // so holding its monitor here means no other wallet write can land between the
            // precondition read and the change (the lock is reentrant).
            synchronized (money) {
                if (expected != null) {
                    try {
                        Optional<WalletAccount> wallet = money.accountByAccountId(targetAccountId);
                        long current = wallet.map(WalletAccount::balance).orElse(-1L);
                        if (current != expected) {
                            return new Applied(null, current);
                        }
                    } catch (Exception exception) {
                        throw new RuntimeException(exception);
                    }
                }
                return new Applied(adminOperations.change(action, targetMc.get(), amount, reason,
                        actorMc, actor.username(), settlementKey), null);
            }
        });
        if (applied == null) {
            return Outcome.rejected("expired", "Not run: deadline passed.");
        }
        if (applied.result() == null) {
            JsonObject detail = new JsonObject();
            detail.addProperty("currentBalance", applied.current());
            return new Outcome("REJECTED", "precondition_failed",
                    "The balance changed to $" + applied.current() + " since you opened the form. Review and submit again.",
                    detail, null, null, true);
        }
        AdminOperations.MoneyResult result = applied.result();
        if (!result.success()) {
            Outcome outcome = "storage_failure".equals(result.code())
                    ? Outcome.failed(result.code(), result.message())
                    : Outcome.rejected(result.code(), result.message());
            return outcome;
        }
        JsonObject json = new JsonObject();
        json.addProperty("transactionId", String.valueOf(result.transactionId()));
        json.addProperty("player", target.get().username());
        if (result.balanceBefore() != null) {
            json.addProperty("balanceBefore", result.balanceBefore());
        }
        if (result.balanceAfter() != null) {
            json.addProperty("balanceAfter", result.balanceAfter());
        }
        json.addProperty("replayed", result.replayed());
        JsonObject before = new JsonObject();
        if (result.balanceBefore() != null) {
            before.addProperty("balance", result.balanceBefore());
        }
        JsonObject after = new JsonObject();
        if (result.balanceAfter() != null) {
            after.addProperty("balance", result.balanceAfter());
        }
        after.addProperty("transactionId", String.valueOf(result.transactionId()));
        return Outcome.applied(json).withAudit(before, after);
    }

    // --- admin email codes ---

    private Outcome mfaRequest(Map<String, Object> params, Actor actor) throws SQLException {
        if (email == null || !email.isEmailConfigured()) {
            return Outcome.rejected("email_unavailable",
                    "Email codes are not configured on the server. Use in-game commands, or ask an operator to configure email.");
        }
        Optional<Account> account = accounts.findById(actor.accountId());
        if (account.isEmpty()) {
            return Outcome.rejected("bad_session", "Account not found.");
        }
        EmailChallengeService.IssueResult issued = email.issueForWebSession(account.get(), actor.sessionId());
        JsonObject result = new JsonObject();
        result.addProperty("purpose", String.valueOf(params.get("purpose")));
        return switch (issued) {
            case EmailChallengeService.IssueResult.Sent sent -> {
                result.addProperty("maskedEmail", sent.maskedEmail());
                result.addProperty("expiresInSeconds", email.codeTtlSeconds());
                yield Outcome.applied(result);
            }
            case EmailChallengeService.IssueResult.Cooldown cooldown -> {
                result.addProperty("retryAfterSeconds", cooldown.retryAfterSeconds());
                yield new Outcome("REJECTED", "cooldown",
                        cooldown.retryAfterSeconds() > 120
                                ? "Too many codes were requested in the last hour. Try again in "
                                        + (cooldown.retryAfterSeconds() + 59) / 60 + " minutes."
                                : "A code was sent recently. Try again in " + cooldown.retryAfterSeconds() + " s.",
                        result, null, null, true);
            }
            case EmailChallengeService.IssueResult.EmailUnavailable ignored ->
                    Outcome.failed("email_unavailable", "The email could not be sent. Try again shortly.");
            case EmailChallengeService.IssueResult.InternalError ignored ->
                    Outcome.failed("internal_error", "The code could not be issued.");
        };
    }

    private Outcome mfaVerify(Claimed command, Actor actor) throws SQLException {
        if (email == null) {
            return Outcome.rejected("email_unavailable", "Email codes are not configured on the server.");
        }
        String code = "";
        if (command.secretJson() != null) {
            JsonObject secret = JsonParser.parseString(command.secretJson()).getAsJsonObject();
            if (secret.has("code")) {
                code = secret.get("code").getAsString();
            }
        }
        if (!code.matches("^[0-9]{4,10}$")) {
            return Outcome.rejected("invalid_code", "Enter the digits from the email.");
        }
        EmailChallengeService.WebVerifyResult verified = email.verifyForWebSession(actor.accountId(), actor.sessionId(), code);
        return switch (verified) {
            case EmailChallengeService.WebVerifyResult.Success ignored -> {
                if (!webSessions.setMfaVerifiedAt(actor.sessionId(), actor.accountId())
                        || !webSessions.setStepUpAt(actor.sessionId(), actor.accountId())) {
                    yield Outcome.rejected("bad_session", "Your session ended before the code was verified.");
                }
                JsonObject result = new JsonObject();
                result.addProperty("elevatedUntil", Instant.now().plus(WebCommandProcessor.MFA_WINDOW).toString());
                result.addProperty("stepUpUntil", Instant.now().plus(WebCommandProcessor.STEP_UP_WINDOW).toString());
                yield Outcome.applied(result);
            }
            case EmailChallengeService.WebVerifyResult.InvalidCode invalid -> {
                JsonObject result = new JsonObject();
                result.addProperty("attemptsRemaining", invalid.attemptsRemaining());
                yield new Outcome("REJECTED", "invalid_code",
                        "That code is not right. " + invalid.attemptsRemaining() + " attempt(s) left.", result, null, null, true);
            }
            case EmailChallengeService.WebVerifyResult.Expired ignored ->
                    Outcome.rejected("code_expired", "That code has expired. Request a new one.");
            case EmailChallengeService.WebVerifyResult.AttemptsExhausted ignored ->
                    Outcome.rejected("attempts_exhausted", "Too many wrong attempts. Request a new code.");
            case EmailChallengeService.WebVerifyResult.NoChallenge ignored ->
                    Outcome.rejected("no_challenge", "No code is pending for this browser session. Request one first.");
            case EmailChallengeService.WebVerifyResult.InternalError ignored ->
                    Outcome.failed("internal_error", "The code could not be checked.");
        };
    }

    // --- sessions ---

    private Outcome selfRevokeAll(Actor actor, Dispatch dispatch) throws Exception {
        int web = webSessions.revokeAllForAccount(actor.accountId(), WebSessionRepository.REASON_ADMIN);
        int remember = rememberSessions == null ? 0
                : rememberSessions.revokeAllForAccount(actor.accountId(), RememberSessionRepository.REASON_ADMIN);
        JsonObject result = new JsonObject();
        result.addProperty("webSessionsRevoked", web);
        result.addProperty("gameSessionsRevoked", remember);
        return Outcome.applied(result).withoutAudit();
    }

    private Outcome sessionsRevoke(Map<String, Object> params, Actor actor, Dispatch dispatch) throws Exception {
        String username = (String) params.get("player");
        Optional<Account> target = accounts.findByUsernameIgnoreCase(username);
        if (target.isEmpty()) {
            return Outcome.rejected("target_not_found", "No LarpSMP account named '" + username + "'.");
        }
        UUID targetId = target.get().id();
        boolean targetPrivileged = isAdminAccount(targetId);
        if (targetPrivileged && !actor.serverOperator()) {
            return Outcome.rejected("actor_not_authorized", "Only a server operator can end an admin's sessions.");
        }
        if (targetPrivileged && !actor.steppedUp()) {
            return Outcome.rejected("step_up_required", "Ending an admin's sessions needs a fresh email code.");
        }
        int web = webSessions.revokeAllForAccount(targetId, WebSessionRepository.REASON_ADMIN);
        int remember = rememberSessions == null ? 0
                : rememberSessions.revokeAllForAccount(targetId, RememberSessionRepository.REASON_ADMIN);
        dispatch.onMain(() -> {
            kicker.accept(targetId, "Your LarpSMP sessions were ended by an admin. Log in again.");
            return Boolean.TRUE;
        });
        JsonObject result = new JsonObject();
        result.addProperty("player", target.get().username());
        result.addProperty("webSessionsRevoked", web);
        result.addProperty("gameSessionsRevoked", remember);
        return Outcome.applied(result);
    }

    private boolean isAdminAccount(UUID accountId) throws SQLException {
        try (var conn = webSessionsDataSourceConnection()) {
            try (var stmt = conn.prepareStatement("""
                    SELECT EXISTS (SELECT 1 FROM account_plugin_admins WHERE account_id = ?)
                        OR EXISTS (SELECT 1 FROM account_server_operators WHERE account_id = ?)
                    """)) {
                stmt.setObject(1, accountId);
                stmt.setObject(2, accountId);
                try (var rs = stmt.executeQuery()) {
                    rs.next();
                    return rs.getBoolean(1);
                }
            }
        }
    }

    private java.sql.Connection webSessionsDataSourceConnection() throws SQLException {
        return webSessions.dataSource().getConnection();
    }

    // --- captain ---

    private Outcome captainAuctionRep(Map<String, Object> params, Actor actor, Dispatch dispatch) throws Exception {
        String username = (String) params.get("player");
        Optional<Account> nominee = accounts.findByUsernameIgnoreCase(username);
        if (nominee.isEmpty()) {
            return Outcome.rejected("target_not_found", "No LarpSMP account named '" + username + "'.");
        }
        UUID nomineeId = nominee.get().id();
        UUID captainTeam = actor.captainTeamId();
        AuctionService.RepResult repResult = dispatch.onMain(() -> {
            Optional<Team> team = teams.getTeam(captainTeam);
            if (team.isEmpty() || !actor.accountId().equals(team.get().captainAccountId())) {
                return null;
            }
            Optional<Team> nomineeTeam = teams.teamOf(nomineeId);
            if (nomineeTeam.isEmpty() || !nomineeTeam.get().id().equals(captainTeam) || !teams.isCompetitor(nomineeId)) {
                return new AuctionService.RepResult.NotOnTeam();
            }
            return auctions.registerRepresentative(nomineeId);
        });
        if (repResult == null) {
            return Outcome.rejected("actor_not_authorized", "You are no longer this team's captain.");
        }
        return switch (repResult) {
            case AuctionService.RepResult.Ok ok -> {
                JsonObject result = new JsonObject();
                result.addProperty("player", nominee.get().username());
                result.addProperty("team", ok.team().displayName());
                yield Outcome.applied(result);
            }
            case AuctionService.RepResult.NoSession ignored ->
                    Outcome.rejected("no_session", "There is no open auction session.");
            case AuctionService.RepResult.Locked ignored ->
                    Outcome.rejected("reps_locked", "Bidders are locked once the first lot opens.");
            case AuctionService.RepResult.NotOnTeam ignored ->
                    Outcome.rejected("not_on_team", "That player is not a competitor on your team.");
            case AuctionService.RepResult.AlreadyOtherTeam ignored ->
                    Outcome.rejected("other_team", "That player already represents another team.");
            case AuctionService.RepResult.Failed failed ->
                    Outcome.failed("storage_failure", "Could not save the bidder: " + failed.message());
        };
    }

    // --- competition ---

    private Outcome scheduleUpsert(Map<String, Object> params) throws SQLException {
        try {
            UUID id = competition.upsertSchedule((UUID) params.get("id"), (String) params.get("kind"),
                    (String) params.get("label"), (Instant) params.get("startsAt"), (Instant) params.get("endsAt"),
                    (String) params.get("notes"));
            JsonObject result = new JsonObject();
            result.addProperty("id", id.toString());
            return Outcome.applied(result);
        } catch (IllegalArgumentException exception) {
            return Outcome.rejected("invalid_payload", exception.getMessage());
        }
    }

    private Outcome scheduleDelete(Map<String, Object> params) throws SQLException {
        if (!competition.deleteSchedule((UUID) params.get("id"))) {
            return Outcome.rejected("not_found", "That schedule entry no longer exists.");
        }
        return Outcome.applied(new JsonObject());
    }

    private Outcome timezone(Map<String, Object> params) throws SQLException {
        competition.setTimezone((String) params.get("timezone"));
        JsonObject result = new JsonObject();
        result.addProperty("timezone", (String) params.get("timezone"));
        return Outcome.applied(result);
    }

    private Outcome policySet(Map<String, Object> params, Actor actor) throws SQLException {
        String key = (String) params.get("setting");
        String requested = (String) params.get("value");
        java.util.Optional<String> stored = policy.set(key, requested, actor.accountId());
        if (stored.isEmpty()) {
            return Outcome.rejected("invalid_policy_value", "'" + requested + "' is not a valid value for " + key + ".");
        }
        logger.info("Policy " + key + " set to " + stored.get() + " by " + actor.username() + " (web)");
        JsonObject result = new JsonObject();
        result.addProperty("setting", key);
        result.addProperty("value", stored.get());
        return Outcome.applied(result);
    }

    private Outcome cutoffSet(Map<String, Object> params) throws SQLException {
        try {
            competition.setCutoff((Instant) params.get("at"));
        } catch (IllegalStateException exception) {
            return Outcome.rejected("competition_frozen", exception.getMessage());
        }
        JsonObject result = new JsonObject();
        result.addProperty("frozen", money.isFrozen());
        return Outcome.applied(result);
    }

    private Outcome cutoffNow(Actor actor) {
        if (money.isFrozen() && competition.isFreezePersisted()) {
            return Outcome.rejected("competition_frozen", "The competition is already frozen.");
        }
        if (!competition.freeze("declared by " + actor.username() + " (web)", actor.accountId())) {
            // Money is frozen in memory (the safe side) but the database write failed; it is retried every 10 s.
            return Outcome.failed("freeze_not_saved",
                    "Money is frozen, but the freeze could not be saved to the database yet. It is retried "
                            + "automatically; check the server log and do not restart before it saves.");
        }
        JsonObject result = new JsonObject();
        result.addProperty("frozen", money.isFrozen());
        return Outcome.applied(result);
    }

    private Outcome resultsPublish(Map<String, Object> params) throws SQLException {
        try {
            int version = competition.publishResults("yes".equals(params.get("revealHidden")));
            JsonObject result = new JsonObject();
            result.addProperty("version", version);
            return Outcome.applied(result);
        } catch (IllegalStateException exception) {
            return Outcome.rejected("not_ready", exception.getMessage());
        }
    }
}
