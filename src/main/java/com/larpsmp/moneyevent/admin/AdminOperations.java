package com.larpsmp.moneyevent.admin;

import com.larpsmp.moneyevent.auth.AccountIdentity;
import com.larpsmp.moneyevent.auth.AccountRepository;
import com.larpsmp.moneyevent.wallet.MoneyAuditContext;
import com.larpsmp.moneyevent.wallet.MoneyService;
import com.larpsmp.moneyevent.wallet.TransactionResult;
import com.larpsmp.moneyevent.wallet.TransactionStatus;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.Nullable;

/**
 * Settlement-keyed admin money changes for web commands.
 *
 * <p>Uses the same {@link MoneyService} funnel as {@code /larp money}; the only difference is the
 * {@code ADMIN_CMD} settlement key (the web command id), which makes a re-run after a crash return
 * the original transaction instead of paying twice. Must be called on the main thread, like the
 * in-game command.
 */
public final class AdminOperations {

    public enum MoneyAction { GIVE, TAKE, SET }

    public record MoneyResult(
            boolean success,
            String code,
            String message,
            @Nullable Long balanceBefore,
            @Nullable Long balanceAfter,
            @Nullable UUID transactionId,
            boolean replayed) {

        static MoneyResult rejected(String code, String message) {
            return new MoneyResult(false, code, message, null, null, null, false);
        }
    }

    private final MoneyService money;
    private final AccountRepository accounts;
    private final Logger logger;

    public AdminOperations(MoneyService money, AccountRepository accounts, Logger logger) {
        this.money = money;
        this.accounts = accounts;
        this.logger = logger;
    }

    /** Resolve the Minecraft identity that keys a wallet (off main is fine: plain JDBC). */
    public Optional<UUID> minecraftUuidOf(UUID accountId) {
        try {
            return accounts.findIdentityByAccountId(accountId).map(AccountIdentity::minecraftUuid);
        } catch (SQLException exception) {
            logger.log(Level.WARNING, "Identity lookup failed for " + accountId, exception);
            return Optional.empty();
        }
    }

    public MoneyResult change(MoneyAction action, UUID targetMinecraftUuid, long amount, String reason,
                              @Nullable UUID actorMinecraftUuid, String actorUsername, String settlementKey) {
        String verb = action.name().toLowerCase(java.util.Locale.ROOT);
        MoneyAuditContext context = new MoneyAuditContext(
                "MONEY_" + action.name(), "web:money." + verb, actorUsername + " (web)", "WEB");
        TransactionResult result;
        try {
            result = switch (action) {
                case GIVE -> money.adminAdd(targetMinecraftUuid, amount, reason, actorMinecraftUuid, context, settlementKey);
                case TAKE -> money.adminRemove(targetMinecraftUuid, amount, reason, actorMinecraftUuid, context, settlementKey);
                case SET -> money.adminSet(targetMinecraftUuid, amount, reason, actorMinecraftUuid, context, settlementKey);
            };
        } catch (RuntimeException exception) {
            logger.log(Level.SEVERE, "Admin money change failed", exception);
            return MoneyResult.rejected("storage_failure", "Database error; no money was moved.");
        }
        if (result.status() == TransactionStatus.SUCCESS) {
            boolean replayed = result.sourceBalanceAfter() == null;
            return new MoneyResult(true, "applied", replayed ? "Already applied earlier (no second payment)." : "Applied.",
                    result.sourceBalanceBefore(), result.sourceBalanceAfter(), result.transactionId(), replayed);
        }
        String message = result.failureReason() == null || result.failureReason().isBlank()
                ? result.status().name() : result.failureReason();
        return MoneyResult.rejected(switch (result.status()) {
            case FROZEN -> "competition_frozen";
            case INSUFFICIENT_FUNDS -> "insufficient_funds";
            case WALLET_NOT_FOUND -> "wallet_not_found";
            case INVALID_AMOUNT -> "invalid_amount";
            case INVALID_REASON -> "invalid_reason";
            case STORAGE_FAILURE -> "storage_failure";
            default -> "transaction_failed";
        }, message);
    }
}
