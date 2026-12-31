package com.larpsmp.moneyevent.admin;

import com.larpsmp.moneyevent.auth.AccountRepository;
import com.larpsmp.moneyevent.auth.AccountIdentity;
import com.larpsmp.moneyevent.wallet.MoneyAuditContext;
import com.larpsmp.moneyevent.wallet.MoneyService;
import com.larpsmp.moneyevent.wallet.TransactionResult;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

public final class AdminOperations {

    private final MoneyService money;
    private final AccountRepository accounts;
    private final Logger logger;

    public AdminOperations(MoneyService money, AccountRepository accounts, Logger logger) {
        this.money = money;
        this.accounts = accounts;
        this.logger = logger;
    }

    public record MoneyResult(
            boolean success,
            String code,
            String message,
            Long balanceBefore,
            Long balanceAfter,
            UUID transactionId) {

        public static MoneyResult ok(TransactionResult tx) {
            return new MoneyResult(true, "applied", "OK",
                    tx.sourceBalanceBefore(), tx.sourceBalanceAfter(), tx.transactionId());
        }

        public static MoneyResult rejected(String code, String message) {
            return new MoneyResult(false, code, message, null, null, null);
        }
    }

    public MoneyResult give(UUID targetAccountId, long amount, String reason,
                            UUID actorAccountId, String actorUsername, String settlementKey) {
        return moneyChange("give", targetAccountId, amount, reason, actorAccountId, actorUsername, settlementKey);
    }

    public MoneyResult take(UUID targetAccountId, long amount, String reason,
                            UUID actorAccountId, String actorUsername, String settlementKey) {
        return moneyChange("take", targetAccountId, amount, reason, actorAccountId, actorUsername, settlementKey);
    }

    public MoneyResult set(UUID targetAccountId, long amount, String reason,
                           UUID actorAccountId, String actorUsername, String settlementKey) {
        return moneyChange("set", targetAccountId, amount, reason, actorAccountId, actorUsername, settlementKey);
    }

    private MoneyResult moneyChange(String action, UUID targetAccountId, long amount,
                                    String reason, UUID actorAccountId, String actorUsername,
                                    String settlementKey) {
        try {
            Optional<AccountIdentity> targetIdentity = accounts.findIdentityByAccountId(targetAccountId);
            if (targetIdentity.isEmpty()) {
                return MoneyResult.rejected("target_not_found",
                        "Account " + targetAccountId + " has no linked Minecraft identity");
            }
            UUID targetMinecraftUuid = targetIdentity.get().minecraftUuid();

            Optional<AccountIdentity> actorIdentity = accounts.findIdentityByAccountId(actorAccountId);
            UUID actorMinecraftUuid = actorIdentity.map(AccountIdentity::minecraftUuid).orElse(null);

            MoneyAuditContext context = new MoneyAuditContext(
                    "MONEY_" + action.toUpperCase(),
                    "web:money." + action,
                    actorUsername + " (web)",
                    "WEB");

            TransactionResult result = switch (action) {
                case "give" -> money.adminAdd(targetMinecraftUuid, amount, reason,
                        actorMinecraftUuid, context, settlementKey);
                case "take" -> money.adminRemove(targetMinecraftUuid, amount, reason,
                        actorMinecraftUuid, context, settlementKey);
                case "set" -> money.adminSet(targetMinecraftUuid, amount, reason,
                        actorMinecraftUuid, context, settlementKey);
                default -> throw new IllegalArgumentException("Unknown action: " + action);
            };

            if (!result.successful()) {
                return MoneyResult.rejected("transaction_failed",
                        result.failureReason() != null ? result.failureReason() : "Transaction failed");
            }

            return MoneyResult.ok(result);
        } catch (SQLException e) {
            logger.severe("AdminOperations.moneyChange failed: " + e.getMessage());
            return MoneyResult.rejected("internal_error", "Database error during money operation");
        }
    }
}
