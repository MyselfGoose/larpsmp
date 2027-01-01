package com.larpsmp.moneyevent.command;

import com.larpsmp.moneyevent.acehunt.AceHuntCommandController;
import com.larpsmp.moneyevent.auction.AuctionCommandController;
import com.larpsmp.moneyevent.finale.FinaleCommandController;
import com.larpsmp.moneyevent.gladiator.GladiatorCommandController;
import com.larpsmp.moneyevent.auth.Account;
import com.larpsmp.moneyevent.auth.AccountAdminRepository;
import com.larpsmp.moneyevent.auth.AccountAdminService;
import com.larpsmp.moneyevent.auth.AccountRepository;
import com.larpsmp.moneyevent.auth.AccountServerOperatorRepository;
import com.larpsmp.moneyevent.auth.MoneyAdminAction;
import com.larpsmp.moneyevent.auth.MoneyAdminAuthorizer;
import com.larpsmp.moneyevent.auth.RememberSessionRepository;
import com.larpsmp.moneyevent.capture.CaptureCommandController;
import com.larpsmp.moneyevent.combat.JdbcCombatKillRepository;
import com.larpsmp.moneyevent.display.BalanceDisplayControl;
import com.larpsmp.moneyevent.spawn.SpawnCommandController;
import com.larpsmp.moneyevent.notification.PaymentNotificationStore;
import com.larpsmp.moneyevent.team.Team;
import com.larpsmp.moneyevent.team.TeamCommandController;
import com.larpsmp.moneyevent.team.TeamService;
import com.larpsmp.moneyevent.wallet.MoneyAuditContext;
import com.larpsmp.moneyevent.wallet.MoneyFormats;
import com.larpsmp.moneyevent.wallet.MoneyService;
import com.larpsmp.moneyevent.wallet.TransactionResult;
import com.larpsmp.moneyevent.wallet.WalletAccount;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

public final class MoneyCommandController {
    private static final List<String> VISIBILITY_SCOPES = List.of("teamtotals", "allplayers", "player");

    private final MoneyService money;
    private final PlayerLookup lookup;
    private final OnlinePlayerAccess onlinePlayers;
    private final PaymentNotificationStore notifications;
    private final Consumer<String> errorLogger;
    private final MoneyAdminAuthorizer authorizer;
    private final @Nullable TeamCommandController teamCommands;
    private final @Nullable TeamService teams;
    private final @Nullable BalanceDisplayControl balanceDisplay;
    private final @Nullable AccountAdminService accountAdmins;
    private final @Nullable CaptureCommandController captureCommands;
    private final @Nullable SpawnCommandController spawnCommands;
    private final @Nullable AuctionCommandController auctionCommands;
    private final @Nullable AceHuntCommandController aceHuntCommands;
    private final @Nullable GladiatorCommandController gladiatorCommands;
    private final @Nullable FinaleCommandController finaleCommands;
    private final @Nullable JdbcCombatKillRepository killRepository;
    private final @Nullable AccountRepository accounts;
    private @Nullable RememberSessionRepository rememberSessions;

    public MoneyCommandController(
            MoneyService money,
            PlayerLookup lookup,
            OnlinePlayerAccess onlinePlayers,
            PaymentNotificationStore notifications,
            Consumer<String> errorLogger,
            MoneyAdminAuthorizer authorizer) {
        this(money, lookup, onlinePlayers, notifications, errorLogger, authorizer, null, null, null, null, null, null,
                null, null, null, null, null, null);
    }

    public MoneyCommandController(
            MoneyService money,
            PlayerLookup lookup,
            OnlinePlayerAccess onlinePlayers,
            PaymentNotificationStore notifications,
            Consumer<String> errorLogger,
            MoneyAdminAuthorizer authorizer,
            @Nullable TeamCommandController teamCommands) {
        this(money, lookup, onlinePlayers, notifications, errorLogger, authorizer, teamCommands, null, null, null,
                null, null, null, null, null, null, null, null);
    }

    public MoneyCommandController(
            MoneyService money,
            PlayerLookup lookup,
            OnlinePlayerAccess onlinePlayers,
            PaymentNotificationStore notifications,
            Consumer<String> errorLogger,
            MoneyAdminAuthorizer authorizer,
            @Nullable TeamCommandController teamCommands,
            @Nullable TeamService teams,
            @Nullable BalanceDisplayControl balanceDisplay) {
        this(money, lookup, onlinePlayers, notifications, errorLogger, authorizer, teamCommands, teams,
                balanceDisplay, null, null, null, null, null, null, null, null, null);
    }

    public MoneyCommandController(
            MoneyService money,
            PlayerLookup lookup,
            OnlinePlayerAccess onlinePlayers,
            PaymentNotificationStore notifications,
            Consumer<String> errorLogger,
            MoneyAdminAuthorizer authorizer,
            @Nullable TeamCommandController teamCommands,
            @Nullable TeamService teams,
            @Nullable BalanceDisplayControl balanceDisplay,
            @Nullable AccountAdminService accountAdmins) {
        this(money, lookup, onlinePlayers, notifications, errorLogger, authorizer, teamCommands, teams,
                balanceDisplay, accountAdmins, null, null, null, null, null, null, null, null);
    }

    public MoneyCommandController(
            MoneyService money,
            PlayerLookup lookup,
            OnlinePlayerAccess onlinePlayers,
            PaymentNotificationStore notifications,
            Consumer<String> errorLogger,
            MoneyAdminAuthorizer authorizer,
            @Nullable TeamCommandController teamCommands,
            @Nullable TeamService teams,
            @Nullable BalanceDisplayControl balanceDisplay,
            @Nullable AccountAdminService accountAdmins,
            @Nullable CaptureCommandController captureCommands) {
        this(money, lookup, onlinePlayers, notifications, errorLogger, authorizer, teamCommands, teams,
                balanceDisplay, accountAdmins, captureCommands, null, null, null, null, null, null, null);
    }

    public MoneyCommandController(
            MoneyService money,
            PlayerLookup lookup,
            OnlinePlayerAccess onlinePlayers,
            PaymentNotificationStore notifications,
            Consumer<String> errorLogger,
            MoneyAdminAuthorizer authorizer,
            @Nullable TeamCommandController teamCommands,
            @Nullable TeamService teams,
            @Nullable BalanceDisplayControl balanceDisplay,
            @Nullable AccountAdminService accountAdmins,
            @Nullable CaptureCommandController captureCommands,
            @Nullable SpawnCommandController spawnCommands) {
        this(money, lookup, onlinePlayers, notifications, errorLogger, authorizer, teamCommands, teams,
                balanceDisplay, accountAdmins, captureCommands, spawnCommands, null, null, null, null, null, null);
    }

    public MoneyCommandController(
            MoneyService money,
            PlayerLookup lookup,
            OnlinePlayerAccess onlinePlayers,
            PaymentNotificationStore notifications,
            Consumer<String> errorLogger,
            MoneyAdminAuthorizer authorizer,
            @Nullable TeamCommandController teamCommands,
            @Nullable TeamService teams,
            @Nullable BalanceDisplayControl balanceDisplay,
            @Nullable AccountAdminService accountAdmins,
            @Nullable CaptureCommandController captureCommands,
            @Nullable SpawnCommandController spawnCommands,
            @Nullable JdbcCombatKillRepository killRepository,
            @Nullable AccountRepository accounts) {
        this(money, lookup, onlinePlayers, notifications, errorLogger, authorizer, teamCommands, teams,
                balanceDisplay, accountAdmins, captureCommands, spawnCommands, null, null, null, null,
                killRepository, accounts);
    }

    public MoneyCommandController(
            MoneyService money,
            PlayerLookup lookup,
            OnlinePlayerAccess onlinePlayers,
            PaymentNotificationStore notifications,
            Consumer<String> errorLogger,
            MoneyAdminAuthorizer authorizer,
            @Nullable TeamCommandController teamCommands,
            @Nullable TeamService teams,
            @Nullable BalanceDisplayControl balanceDisplay,
            @Nullable AccountAdminService accountAdmins,
            @Nullable CaptureCommandController captureCommands,
            @Nullable SpawnCommandController spawnCommands,
            @Nullable AuctionCommandController auctionCommands,
            @Nullable JdbcCombatKillRepository killRepository,
            @Nullable AccountRepository accounts) {
        this(money, lookup, onlinePlayers, notifications, errorLogger, authorizer, teamCommands, teams,
                balanceDisplay, accountAdmins, captureCommands, spawnCommands, auctionCommands, null, null, null,
                killRepository, accounts);
    }

    public MoneyCommandController(
            MoneyService money,
            PlayerLookup lookup,
            OnlinePlayerAccess onlinePlayers,
            PaymentNotificationStore notifications,
            Consumer<String> errorLogger,
            MoneyAdminAuthorizer authorizer,
            @Nullable TeamCommandController teamCommands,
            @Nullable TeamService teams,
            @Nullable BalanceDisplayControl balanceDisplay,
            @Nullable AccountAdminService accountAdmins,
            @Nullable CaptureCommandController captureCommands,
            @Nullable SpawnCommandController spawnCommands,
            @Nullable AuctionCommandController auctionCommands,
            @Nullable AceHuntCommandController aceHuntCommands,
            @Nullable JdbcCombatKillRepository killRepository,
            @Nullable AccountRepository accounts) {
        this(money, lookup, onlinePlayers, notifications, errorLogger, authorizer, teamCommands, teams,
                balanceDisplay, accountAdmins, captureCommands, spawnCommands, auctionCommands, aceHuntCommands,
                null, null, killRepository, accounts);
    }

    public MoneyCommandController(
            MoneyService money,
            PlayerLookup lookup,
            OnlinePlayerAccess onlinePlayers,
            PaymentNotificationStore notifications,
            Consumer<String> errorLogger,
            MoneyAdminAuthorizer authorizer,
            @Nullable TeamCommandController teamCommands,
            @Nullable TeamService teams,
            @Nullable BalanceDisplayControl balanceDisplay,
            @Nullable AccountAdminService accountAdmins,
            @Nullable CaptureCommandController captureCommands,
            @Nullable SpawnCommandController spawnCommands,
            @Nullable AuctionCommandController auctionCommands,
            @Nullable AceHuntCommandController aceHuntCommands,
            @Nullable GladiatorCommandController gladiatorCommands,
            @Nullable FinaleCommandController finaleCommands,
            @Nullable JdbcCombatKillRepository killRepository,
            @Nullable AccountRepository accounts) {
        this.money = money;
        this.lookup = lookup;
        this.onlinePlayers = onlinePlayers;
        this.notifications = notifications;
        this.errorLogger = errorLogger;
        this.authorizer = authorizer;
        this.teamCommands = teamCommands;
        this.teams = teams;
        this.balanceDisplay = balanceDisplay;
        this.accountAdmins = accountAdmins;
        this.captureCommands = captureCommands;
        this.spawnCommands = spawnCommands;
        this.auctionCommands = auctionCommands;
        this.aceHuntCommands = aceHuntCommands;
        this.gladiatorCommands = gladiatorCommands;
        this.finaleCommands = finaleCommands;
        this.killRepository = killRepository;
        this.accounts = accounts;
    }

    public void balance(CommandSource source, String[] arguments) {
        if (arguments.length == 0) {
            Optional<UUID> playerId = source.playerId();
            if (playerId.isEmpty()) {
                source.send("Console must specify a player: /balance <player>", MessageKind.ERROR);
                return;
            }
            WalletAccount account = account(playerId.get(), source);
            if (account == null) {
                return;
            }
            source.send("Your balance: " + MoneyFormats.currency(account.balance()), MessageKind.INFO);
            return;
        }
        if (arguments.length != 1) {
            source.send("Usage: /balance [player]", MessageKind.ERROR);
            return;
        }
        PlayerLookupResult resolved = lookup(arguments[0], source);
        if (resolved == null) {
            return;
        }
        WalletAccount account = account(resolved.player().playerId(), source);
        if (account == null) {
            return;
        }
        boolean own = source.playerId().filter(account.playerId()::equals).isPresent();
        if (!own && !authorizer.isAllowed(source, MoneyAdminAction.VISIBILITY)) {
            try {
                if (!money.isBalanceVisible(account.accountId())) {
                    source.send(account.lastKnownUsername() + "'s balance is hidden.", MessageKind.INFO);
                    return;
                }
            } catch (IOException exception) {
                errorLogger.accept("Could not check balance visibility: " + exception.getMessage());
                source.send("The wallet could not be loaded. Please contact an admin.", MessageKind.ERROR);
                return;
            }
        }
        source.send(account.lastKnownUsername() + "'s balance: "
                + MoneyFormats.currency(account.balance()), MessageKind.INFO);
    }

    public void pay(CommandSource source, String[] arguments) {
        if (source.playerId().isEmpty()) {
            source.send("Only players can use /pay.", MessageKind.ERROR);
            return;
        }
        if (arguments.length != 2) {
            source.send("Usage: /pay <player> <amount>", MessageKind.ERROR);
            return;
        }
        Long amount = parsePositiveAmount(arguments[1]);
        if (amount == null) {
            source.send("Amounts must be positive whole dollars.", MessageKind.ERROR);
            return;
        }
        UUID senderId = source.playerId().orElseThrow();
        WalletAccount sender = account(senderId, source);
        if (sender == null) {
            return;
        }
        PlayerLookupResult resolved = lookup(arguments[0], source);
        if (resolved == null) {
            return;
        }
        UUID recipientId = resolved.player().playerId();
        if (senderId.equals(recipientId)) {
            source.send("You cannot pay yourself.", MessageKind.ERROR);
            return;
        }
        WalletAccount recipient = account(recipientId, source);
        if (recipient == null) {
            return;
        }

        String reason = "Player payment from " + senderId + " to " + recipientId;
        TransactionResult result = money.transfer(senderId, recipientId, amount, reason, senderId);
        if (!result.successful()) {
            handlePaymentFailure(source, result);
            return;
        }

        long senderAfter = result.sourceBalanceAfter() == null ? 0L : result.sourceBalanceAfter();
        long recipientAfter = result.destinationBalanceAfter() == null ? 0L : result.destinationBalanceAfter();
        source.send("You sent " + recipient.lastKnownUsername() + " " + MoneyFormats.currency(amount)
                + ". Your balance is now " + MoneyFormats.currency(senderAfter) + ".",
                MessageKind.SUCCESS);
        String recipientMessage = source.name() + " sent you " + MoneyFormats.currency(amount)
                + ". Your balance is now " + MoneyFormats.currency(recipientAfter) + ".";
        if (onlinePlayers.isOnline(recipientId)) {
            onlinePlayers.send(recipientId, recipientMessage, MessageKind.SUCCESS);
            return;
        }
        try {
            notifications.enqueue(recipientId, result.transactionId());
            if (onlinePlayers.isOnline(recipientId)) {
                notifications.deliver(recipientId,
                        message -> onlinePlayers.send(recipientId, message, MessageKind.SUCCESS));
            }
        } catch (IOException exception) {
            errorLogger.accept("Payment " + result.transactionId()
                    + " succeeded but its offline notification could not be saved: " + exception.getMessage());
        }
    }

    public void top(CommandSource source, String[] arguments) {
        if (arguments.length != 1) {
            source.send("Usage: /top <teams|money|kills>", MessageKind.ERROR);
            return;
        }
        String mode = arguments[0].toLowerCase(Locale.ROOT);
        try {
            if (mode.equals("teams")) {
                topTeams(source);
            } else if (mode.equals("money")) {
                topMoney(source);
            } else if (mode.equals("kills")) {
                topKills(source);
            } else {
                source.send("Usage: /top <teams|money|kills>", MessageKind.ERROR);
            }
        } catch (IOException exception) {
            errorLogger.accept("Could not load standings: " + exception.getMessage());
            source.send("Standings could not be loaded. Please contact an admin.", MessageKind.ERROR);
        }
    }

    /**
     * Supplies the remember-me repository after construction (optional admin revoke support).
     * Kept out of the telescoping constructor set to avoid growing every overload.
     */
    public void setRememberSessions(@Nullable RememberSessionRepository rememberSessions) {
        this.rememberSessions = rememberSessions;
    }

    public void larp(CommandSource source, String[] arguments) {
        if (arguments.length >= 1 && captureCommands != null && captureCommands.handle(source, arguments)) {
            return;
        }
        if (arguments.length >= 1 && spawnCommands != null && spawnCommands.handle(source, arguments)) {
            return;
        }
        if (arguments.length >= 1 && auctionCommands != null && auctionCommands.handle(source, arguments)) {
            return;
        }
        if (arguments.length >= 1 && aceHuntCommands != null && aceHuntCommands.handle(source, arguments)) {
            return;
        }
        if (arguments.length >= 1 && gladiatorCommands != null && gladiatorCommands.handle(source, arguments)) {
            return;
        }
        if (arguments.length >= 1 && finaleCommands != null && finaleCommands.handle(source, arguments)) {
            return;
        }
        if (arguments.length >= 1 && teamCommands != null && teamCommands.handle(source, arguments)) {
            return;
        }
        if (arguments.length < 1) {
            source.send(
                    "Usage: /larp <money|killmoney|killreward|visibility|op|deop|ops|serverop|serverdeop|serverops|capture|spawn|auction|acehunt|gladiators|teams|team|captain|tier|role> ...",
                    MessageKind.ERROR);
            return;
        }
        String head = arguments[0].toLowerCase(Locale.ROOT);
        switch (head) {
            case "money" -> larpMoney(source, arguments);
            case "killmoney" -> larpKillMoney(source, arguments);
            case "killreward" -> larpKillReward(source, arguments);
            case "visibility" -> larpVisibility(source, arguments);
            case "op" -> larpOp(source, arguments);
            case "deop" -> larpDeop(source, arguments);
            case "ops" -> larpOps(source);
            case "serverop" -> larpServerOp(source, arguments);
            case "serverdeop" -> larpServerDeop(source, arguments);
            case "serverops" -> larpServerOps(source);
            case "auth" -> larpAuth(source, arguments);
            default -> source.send(
                    "Usage: /larp <money|killmoney|killreward|visibility|op|deop|ops|serverop|serverdeop|serverops|auth|capture|spawn|auction|acehunt|gladiators|teams|team|captain|tier|role> ...",
                    MessageKind.ERROR);
        }
    }

    private void larpAuth(CommandSource source, String[] arguments) {
        if (!allowedPluginAdminManage(source)) {
            return;
        }
        if (arguments.length < 2 || !arguments[1].equalsIgnoreCase("revoke-sessions")) {
            source.send("Usage: /larp auth revoke-sessions <larpsmp-username>", MessageKind.ERROR);
            return;
        }
        if (arguments.length < 3) {
            source.send("Usage: /larp auth revoke-sessions <larpsmp-username>", MessageKind.ERROR);
            return;
        }
        if (accounts == null || rememberSessions == null) {
            source.send("Remember-me sessions are unavailable.", MessageKind.ERROR);
            return;
        }
        String username = arguments[2].trim();
        try {
            Optional<Account> account = accounts.findByUsernameIgnoreCase(username);
            if (account.isEmpty()) {
                source.send("No LarpSMP account named '" + username + "'.", MessageKind.ERROR);
                return;
            }
            int revoked = rememberSessions.revokeAllForAccount(
                    account.get().id(), RememberSessionRepository.REASON_ADMIN);
            source.send("Revoked " + revoked + " remember-me session(s) for '"
                    + account.get().username() + "'. They must log in again next connection.",
                    MessageKind.SUCCESS);
        } catch (Exception exception) {
            errorLogger.accept("Failed to revoke remember-me sessions for '" + username + "': "
                    + exception.getMessage());
            source.send("Could not revoke sessions: a database error occurred.", MessageKind.ERROR);
        }
    }

    private void larpOp(CommandSource source, String[] arguments) {
        if (!requireAccountAdminService(source) || !allowedPluginAdminManage(source)) {
            return;
        }
        if (arguments.length < 2) {
            source.send("Usage: /larp op <larpsmp-username>", MessageKind.ERROR);
            return;
        }
        String username = arguments[1].trim();
        AccountAdminService.GrantResult result = accountAdmins.grantPluginAdmin(username, source.name());
        switch (result) {
            case AccountAdminService.GrantResult.Granted granted -> {
                auditPermission(source, "admin.grant", granted.account());
                source.send("Granted plugin admin to account '" + granted.account().username() + "'.",
                        MessageKind.SUCCESS);
            }
            case AccountAdminService.GrantResult.Already already ->
                    source.send("Account '" + already.account().username() + "' is already a plugin admin.",
                            MessageKind.INFO);
            case AccountAdminService.GrantResult.NotFound ignored ->
                    source.send("No LarpSMP account named '" + username + "'.", MessageKind.ERROR);
            case AccountAdminService.GrantResult.Failed failed ->
                    source.send("Could not grant admin: " + failed.message(), MessageKind.ERROR);
            default -> source.send("Could not grant admin.", MessageKind.ERROR);
        }
    }

    private void larpDeop(CommandSource source, String[] arguments) {
        if (!requireAccountAdminService(source) || !allowedPluginAdminManage(source)) {
            return;
        }
        if (arguments.length < 2) {
            source.send("Usage: /larp deop <larpsmp-username>", MessageKind.ERROR);
            return;
        }
        String username = arguments[1].trim();
        AccountAdminService.GrantResult result = accountAdmins.revokePluginAdmin(username);
        switch (result) {
            case AccountAdminService.GrantResult.Revoked revoked -> {
                auditPermission(source, "admin.revoke", revoked.account());
                source.send("Removed plugin admin from account '" + revoked.account().username() + "'.",
                        MessageKind.SUCCESS);
            }
            case AccountAdminService.GrantResult.StillServerOperator still ->
                    source.send("Account '" + still.account().username()
                                    + "' is a server operator. Use /larp serverdeop first.",
                            MessageKind.ERROR);
            case AccountAdminService.GrantResult.NotAdmin notAdmin ->
                    source.send("Account '" + notAdmin.account().username() + "' is not a plugin admin.",
                            MessageKind.INFO);
            case AccountAdminService.GrantResult.NotFound ignored ->
                    source.send("No LarpSMP account named '" + username + "'.", MessageKind.ERROR);
            case AccountAdminService.GrantResult.Failed failed ->
                    source.send("Could not revoke admin: " + failed.message(), MessageKind.ERROR);
            default -> source.send("Could not revoke admin.", MessageKind.ERROR);
        }
    }

    private void larpOps(CommandSource source) {
        if (!requireAccountAdminService(source) || !allowedPluginAdminManage(source)) {
            return;
        }
        List<AccountAdminRepository.AdminRow> admins = accountAdmins.listAdmins();
        if (admins.isEmpty()) {
            source.send("No plugin admins yet. From console: /larp op <larpsmp-username>", MessageKind.INFO);
            return;
        }
        source.send("— Plugin admins (LarpSMP accounts) —", MessageKind.INFO);
        for (AccountAdminRepository.AdminRow row : admins) {
            source.send("- " + row.username(), MessageKind.INFO);
        }
    }

    private void larpServerOp(CommandSource source, String[] arguments) {
        if (!requireAccountAdminService(source) || !allowedServerOperatorManage(source)) {
            return;
        }
        if (arguments.length < 2) {
            source.send("Usage: /larp serverop <larpsmp-username>", MessageKind.ERROR);
            return;
        }
        String username = arguments[1].trim();
        AccountAdminService.GrantResult result = accountAdmins.grantServerOperator(username, source.name());
        switch (result) {
            case AccountAdminService.GrantResult.Granted granted -> {
                auditPermission(source, "operator.grant", granted.account());
                syncOnlineOp(granted.account().id());
                source.send("Granted server operator to account '" + granted.account().username() + "'.",
                        MessageKind.SUCCESS);
            }
            case AccountAdminService.GrantResult.Already already ->
                    source.send("Account '" + already.account().username() + "' is already a server operator.",
                            MessageKind.INFO);
            case AccountAdminService.GrantResult.NotFound ignored ->
                    source.send("No LarpSMP account named '" + username + "'.", MessageKind.ERROR);
            case AccountAdminService.GrantResult.Failed failed ->
                    source.send("Could not grant server operator: " + failed.message(), MessageKind.ERROR);
            default -> source.send("Could not grant server operator.", MessageKind.ERROR);
        }
    }

    private void larpServerDeop(CommandSource source, String[] arguments) {
        if (!requireAccountAdminService(source) || !allowedServerOperatorManage(source)) {
            return;
        }
        if (arguments.length < 2) {
            source.send("Usage: /larp serverdeop <larpsmp-username>", MessageKind.ERROR);
            return;
        }
        String username = arguments[1].trim();
        AccountAdminService.GrantResult result = accountAdmins.revokeServerOperator(username);
        switch (result) {
            case AccountAdminService.GrantResult.Revoked revoked -> {
                auditPermission(source, "operator.revoke", revoked.account());
                syncOnlineOp(revoked.account().id());
                source.send("Removed server operator from account '" + revoked.account().username() + "'.",
                        MessageKind.SUCCESS);
            }
            case AccountAdminService.GrantResult.NotAdmin notAdmin ->
                    source.send("Account '" + notAdmin.account().username() + "' is not a server operator.",
                            MessageKind.INFO);
            case AccountAdminService.GrantResult.NotFound ignored ->
                    source.send("No LarpSMP account named '" + username + "'.", MessageKind.ERROR);
            case AccountAdminService.GrantResult.Failed failed ->
                    source.send("Could not revoke server operator: " + failed.message(), MessageKind.ERROR);
            default -> source.send("Could not revoke server operator.", MessageKind.ERROR);
        }
    }

    private void larpServerOps(CommandSource source) {
        if (!requireAccountAdminService(source) || !allowedServerOperatorManage(source)) {
            return;
        }
        List<AccountServerOperatorRepository.OperatorRow> operators = accountAdmins.listServerOperators();
        if (operators.isEmpty()) {
            source.send("No server operators yet. From console: /larp serverop <larpsmp-username>",
                    MessageKind.INFO);
            return;
        }
        source.send("— Server operators (LarpSMP accounts) —", MessageKind.INFO);
        for (AccountServerOperatorRepository.OperatorRow row : operators) {
            source.send("- " + row.username(), MessageKind.INFO);
        }
    }

    /**
     * Console and in-game permission changes go to the unified audit trail. A change made from the
     * website is audited by the web command processor (its source is a {@code WebActorSource}).
     */
    private void auditPermission(CommandSource source, String action, Account target) {
        if (source instanceof com.larpsmp.moneyevent.webqueue.WebActorSource) {
            return;
        }
        accountAdmins.recordPermissionChange(source.isConsole() ? "CONSOLE" : "GAME", source.name(), action,
                target, "APPLIED");
    }

    private boolean requireAccountAdminService(CommandSource source) {
        if (accountAdmins != null) {
            return true;
        }
        source.send("Account admin service is not available.", MessageKind.ERROR);
        return false;
    }

    private boolean allowedPluginAdminManage(CommandSource source) {
        if (source.isConsole() || source.isPluginAdmin() || source.isServerOperator()) {
            return true;
        }
        source.send("You are not authorized to perform that action.", MessageKind.ERROR);
        return false;
    }

    private boolean allowedServerOperatorManage(CommandSource source) {
        if (source.isConsole() || source.isServerOperator()) {
            return true;
        }
        source.send("You are not authorized to manage server operators.", MessageKind.ERROR);
        return false;
    }

    private void syncOnlineOp(UUID accountId) {
        if (accountAdmins == null) {
            return;
        }
        accountAdmins.syncBukkitOperatorIfOnline(accountId, uuid -> {
            Player player = Bukkit.getPlayer(uuid);
            return player != null && player.isOnline() ? player : null;
        });
    }

    private void topTeams(CommandSource source) throws IOException {
        if (teams == null) {
            source.send("Teams are not available.", MessageKind.ERROR);
            return;
        }
        if (!authorizer.isAllowed(source, MoneyAdminAction.VISIBILITY) && !money.teamTotalsVisible()) {
            source.send("Team totals are currently hidden.", MessageKind.INFO);
            return;
        }
        List<Team> teamList = new ArrayList<>(teams.listTeams());
        if (teamList.isEmpty()) {
            source.send("No teams registered.", MessageKind.INFO);
            return;
        }
        List<TeamStanding> standings = new ArrayList<>();
        for (Team team : teamList) {
            standings.add(new TeamStanding(team.displayName(), money.teamWealth(team.id())));
        }
        standings.sort(Comparator.comparingLong(TeamStanding::wealth).reversed()
                .thenComparing(TeamStanding::name, String.CASE_INSENSITIVE_ORDER));
        source.send(StandingsMessages.title("Team wealth"));
        int rank = 1;
        for (TeamStanding standing : standings) {
            source.send(StandingsMessages.entry(rank, standing.name(), standing.wealth()));
            rank++;
        }
    }

    private void topMoney(CommandSource source) throws IOException {
        boolean admin = authorizer.isAllowed(source, MoneyAdminAction.VISIBILITY);
        if (!admin && !money.playerBalancesVisible()) {
            source.send("Player balances are currently hidden.", MessageKind.INFO);
            return;
        }
        List<WalletAccount> standings = admin
                ? money.competitorStandings()
                : money.visibleCompetitorStandings();
        if (standings.isEmpty()) {
            source.send("No competitor balances yet.", MessageKind.INFO);
            return;
        }
        source.send(StandingsMessages.title("Personal wealth"));
        int rank = 1;
        for (WalletAccount wallet : standings) {
            source.send(StandingsMessages.entry(rank, wallet.lastKnownUsername(), wallet.balance()));
            rank++;
        }
    }

    private void topKills(CommandSource source) throws IOException {
        if (killRepository == null || accounts == null) {
            source.send("Kill standings are not available.", MessageKind.ERROR);
            return;
        }
        try {
            List<JdbcCombatKillRepository.KillerKillCount> rows = killRepository.normalKillLeaderboard(50);
            if (rows.isEmpty()) {
                source.send("No kills recorded yet.", MessageKind.INFO);
                return;
            }
            source.send(StandingsMessages.title("Kill standings"));
            int rank = 1;
            for (JdbcCombatKillRepository.KillerKillCount row : rows) {
                String name = resolveAccountUsername(row.killerAccountId());
                source.send(StandingsMessages.killEntry(rank, name, row.kills()));
                rank++;
            }
        } catch (SQLException exception) {
            throw new IOException("Could not load kill standings: " + exception.getMessage(), exception);
        }
    }

    private String resolveAccountUsername(UUID accountId) throws SQLException {
        Optional<Account> account = accounts.findById(accountId);
        if (account.isPresent()) {
            return account.get().username();
        }
        return accountId.toString();
    }

    private void larpMoney(CommandSource source, String[] arguments) {
        if (arguments.length < 2) {
            source.send("Usage: /larp money <give|take|set> <player> <amount> <reason...>", MessageKind.ERROR);
            return;
        }
        String operation = arguments[1].toLowerCase(Locale.ROOT);
        switch (operation) {
            case "give" -> adminChange(source, arguments, MoneyAdminAction.MONEY_GIVE);
            case "take" -> adminChange(source, arguments, MoneyAdminAction.MONEY_TAKE);
            case "set" -> adminChange(source, arguments, MoneyAdminAction.MONEY_SET);
            default -> source.send("Unknown protected money operation.", MessageKind.ERROR);
        }
    }

    private void larpKillMoney(CommandSource source, String[] arguments) {
        if (!allowed(source, MoneyAdminAction.KILL_MONEY)) {
            return;
        }
        if (arguments.length < 2) {
            source.send("Usage: /larp killmoney <global|event|player|status> ...", MessageKind.ERROR);
            return;
        }
        String scope = arguments[1].toLowerCase(Locale.ROOT);
        String actor = source.name();
        String senderType = source.isConsole() ? "CONSOLE" : "PLAYER";
        try {
            switch (scope) {
                case "status" -> {
                    MoneyService.KillMoneyStatus status = money.killMoneyStatus();
                    source.send("Kill money global: " + (status.killMoneyGlobal() ? "on" : "off"),
                            MessageKind.INFO);
                    source.send("Team totals visible: " + (status.teamTotalsVisible() ? "yes" : "no"),
                            MessageKind.INFO);
                    source.send("Reward rotation index: " + status.rewardRotationIndex(), MessageKind.INFO);
                    for (Map.Entry<Integer, Long> entry : status.killPrices().entrySet()) {
                        source.send("Tier " + entry.getKey() + " death price: "
                                + MoneyFormats.currency(entry.getValue()), MessageKind.INFO);
                    }
                }
                case "global" -> {
                    if (arguments.length < 3) {
                        source.send("Usage: /larp killmoney global <on|off>", MessageKind.ERROR);
                        return;
                    }
                    Boolean enabled = parseOnOff(arguments[2]);
                    if (enabled == null) {
                        source.send("Use on or off.", MessageKind.ERROR);
                        return;
                    }
                    String reason = joinReason(arguments, 3);
                    money.setKillMoneyGlobal(enabled, actor, senderType, reason);
                    source.send("Kill money global is now " + (enabled ? "on" : "off") + ".",
                            MessageKind.SUCCESS);
                }
                case "event" -> handleKillMoneyEvent(source, arguments, actor, senderType);
                case "player" -> handleKillMoneyPlayer(source, arguments, actor, senderType);
                default -> source.send("Usage: /larp killmoney <global|event|player|status> ...",
                        MessageKind.ERROR);
            }
        } catch (IOException exception) {
            errorLogger.accept("Kill money command failed: " + exception.getMessage());
            source.send("Could not update kill money settings.", MessageKind.ERROR);
        }
    }

    private void handleKillMoneyEvent(
            CommandSource source, String[] arguments, String actor, String senderType) throws IOException {
        if (arguments.length < 4) {
            source.send("Usage: /larp killmoney event <eventId> <on|off|add|remove|clear> [player]",
                    MessageKind.ERROR);
            return;
        }
        String eventId = arguments[2];
        String op = arguments[3].toLowerCase(Locale.ROOT);
        switch (op) {
            case "on", "off" -> {
                boolean enabled = op.equals("on");
                String reason = joinReason(arguments, 4);
                money.setKillMoneyEvent(eventId, enabled, actor, senderType, reason);
                source.send("Kill money for event '" + eventId + "' is now " + op + ".", MessageKind.SUCCESS);
            }
            case "add" -> {
                if (arguments.length < 5) {
                    source.send("Usage: /larp killmoney event <eventId> add <player>", MessageKind.ERROR);
                    return;
                }
                PlayerLookupResult resolved = lookup(arguments[4], source);
                if (resolved == null) {
                    return;
                }
                WalletAccount wallet = account(resolved.player().playerId(), source);
                if (wallet == null) {
                    return;
                }
                money.addKillMoneyEventParticipant(eventId, wallet.accountId());
                source.send("Added " + wallet.lastKnownUsername() + " to event '" + eventId + "'.",
                        MessageKind.SUCCESS);
            }
            case "remove" -> {
                if (arguments.length < 5) {
                    source.send("Usage: /larp killmoney event <eventId> remove <player>", MessageKind.ERROR);
                    return;
                }
                PlayerLookupResult resolved = lookup(arguments[4], source);
                if (resolved == null) {
                    return;
                }
                WalletAccount wallet = account(resolved.player().playerId(), source);
                if (wallet == null) {
                    return;
                }
                money.removeKillMoneyEventParticipant(eventId, wallet.accountId());
                source.send("Removed " + wallet.lastKnownUsername() + " from event '" + eventId + "'.",
                        MessageKind.SUCCESS);
            }
            case "clear" -> {
                money.clearKillMoneyEventParticipants(eventId);
                source.send("Cleared participants for event '" + eventId + "'.", MessageKind.SUCCESS);
            }
            default -> source.send(
                    "Usage: /larp killmoney event <eventId> <on|off|add|remove|clear> [player]",
                    MessageKind.ERROR);
        }
    }

    private void handleKillMoneyPlayer(
            CommandSource source, String[] arguments, String actor, String senderType) throws IOException {
        if (arguments.length < 4) {
            source.send("Usage: /larp killmoney player <player> <on|off|clear>", MessageKind.ERROR);
            return;
        }
        PlayerLookupResult resolved = lookup(arguments[2], source);
        if (resolved == null) {
            return;
        }
        WalletAccount wallet = account(resolved.player().playerId(), source);
        if (wallet == null) {
            return;
        }
        String op = arguments[3].toLowerCase(Locale.ROOT);
        String reason = joinReason(arguments, 4);
        switch (op) {
            case "on", "off" -> {
                money.setPlayerKillMoneyOverride(wallet.accountId(), op.equals("on"), actor, senderType, reason);
                source.send("Kill money override for " + wallet.lastKnownUsername() + " is now " + op + ".",
                        MessageKind.SUCCESS);
            }
            case "clear" -> {
                money.clearPlayerKillMoneyOverride(wallet.accountId(), actor, senderType, reason);
                source.send("Cleared kill money override for " + wallet.lastKnownUsername() + ".",
                        MessageKind.SUCCESS);
            }
            default -> source.send("Usage: /larp killmoney player <player> <on|off|clear>", MessageKind.ERROR);
        }
    }

    private void larpKillReward(CommandSource source, String[] arguments) {
        if (!allowed(source, MoneyAdminAction.KILL_REWARD)) {
            return;
        }
        if (arguments.length < 4 || !arguments[1].equalsIgnoreCase("set")) {
            source.send("Usage: /larp killreward set <1-4> <amount>", MessageKind.ERROR);
            return;
        }
        Integer tier = parseTier(arguments[2]);
        if (tier == null) {
            source.send("Tier must be 1, 2, 3, or 4.", MessageKind.ERROR);
            return;
        }
        Long amount = parseAmount(arguments[3], true);
        if (amount == null) {
            source.send("Amount must be a non-negative whole dollar amount.", MessageKind.ERROR);
            return;
        }
        String reason = joinReason(arguments, 4);
        try {
            money.setKillReward(tier, amount, source.name(),
                    source.isConsole() ? "CONSOLE" : "PLAYER", reason);
            source.send("Tier " + tier + " death price set to " + MoneyFormats.currency(amount) + ".",
                    MessageKind.SUCCESS);
        } catch (IOException exception) {
            errorLogger.accept("Kill reward set failed: " + exception.getMessage());
            source.send("Could not update kill reward.", MessageKind.ERROR);
        }
    }

    private void larpVisibility(CommandSource source, String[] arguments) {
        if (!allowed(source, MoneyAdminAction.VISIBILITY)) {
            return;
        }
        String scope = arguments.length < 2 ? "" : arguments[1].toLowerCase(Locale.ROOT);
        int modeIndex = scope.equals("player") ? 3 : 2;
        Boolean visible = arguments.length <= modeIndex ? null
                : switch (arguments[modeIndex].toLowerCase(Locale.ROOT)) {
                    case "show" -> true;
                    case "hide" -> false;
                    default -> null;
                };
        if (visible == null || !VISIBILITY_SCOPES.contains(scope)) {
            source.send("Usage: /larp visibility <teamtotals|allplayers|player <name>> <show|hide>",
                    MessageKind.ERROR);
            return;
        }
        String reason = joinReason(arguments, modeIndex + 1);
        String senderType = source.isConsole() ? "CONSOLE" : "PLAYER";
        String state = visible ? "visible" : "hidden";
        try {
            String confirmation;
            switch (scope) {
                case "teamtotals" -> {
                    money.setTeamTotalsVisible(visible, source.name(), senderType, reason);
                    confirmation = "Team totals are now " + state + ".";
                }
                case "allplayers" -> {
                    money.setPlayerBalancesVisible(visible, source.name(), senderType, reason);
                    confirmation = "Player balances are now " + state + ".";
                }
                default -> {
                    PlayerLookupResult resolved = lookup(arguments[2], source);
                    WalletAccount target = resolved == null ? null
                            : account(resolved.player().playerId(), source);
                    if (target == null) {
                        return;
                    }
                    money.setBalanceVisible(target.accountId(), visible, source.name(), senderType, reason);
                    confirmation = target.lastKnownUsername() + "'s balance is now " + state + "."
                            + (visible && !money.playerBalancesVisible()
                                    ? " All player balances are still hidden." : "");
                }
            }
            if (balanceDisplay != null) {
                balanceDisplay.refreshAll();
            }
            source.send(confirmation, MessageKind.SUCCESS);
        } catch (IOException exception) {
            errorLogger.accept("Visibility toggle failed: " + exception.getMessage());
            source.send("Could not update visibility.", MessageKind.ERROR);
        }
    }

    private void adminChange(CommandSource source, String[] arguments, MoneyAdminAction action) {
        if (!allowed(source, action)) {
            return;
        }
        if (arguments.length < 5) {
            source.send("A nonblank reason is required.", MessageKind.ERROR);
            return;
        }
        boolean set = action == MoneyAdminAction.MONEY_SET;
        Long amount = parseAmount(arguments[3], set);
        if (amount == null) {
            source.send(set ? "Balance must be a non-negative whole dollar amount."
                    : "Amounts must be positive whole dollars.", MessageKind.ERROR);
            return;
        }
        String reason = String.join(" ", java.util.Arrays.copyOfRange(arguments, 4, arguments.length)).trim();
        if (reason.isBlank()) {
            source.send("A nonblank reason is required.", MessageKind.ERROR);
            return;
        }
        PlayerLookupResult resolved = lookup(arguments[2], source);
        if (resolved == null) {
            return;
        }
        WalletAccount target = account(resolved.player().playerId(), source);
        if (target == null) {
            return;
        }
        MoneyAuditContext context = new MoneyAuditContext(
                action.name(), "/larp money " + arguments[1].toLowerCase(Locale.ROOT),
                source.name(), source.isConsole() ? "CONSOLE" : "PLAYER");
        TransactionResult result = switch (action) {
            case MONEY_GIVE -> money.add(target.playerId(), amount, reason, source.playerId().orElse(null), context);
            case MONEY_TAKE -> money.remove(target.playerId(), amount, reason, source.playerId().orElse(null), context);
            case MONEY_SET -> money.set(target.playerId(), amount, reason, source.playerId().orElse(null), context);
            default -> throw new IllegalStateException("Not a money mutation: " + action);
        };
        if (!result.successful()) {
            handleAdminFailure(source, result, set);
            return;
        }
        String verb = switch (action) {
            case MONEY_GIVE -> "Added " + MoneyFormats.currency(amount) + " to "
                    + target.lastKnownUsername() + ".";
            case MONEY_TAKE -> "Removed " + MoneyFormats.currency(amount) + " from "
                    + target.lastKnownUsername() + ".";
            case MONEY_SET -> "Set " + target.lastKnownUsername() + "'s balance.";
            default -> "Updated money.";
        };
        source.send(verb, MessageKind.SUCCESS);
        long before = result.sourceBalanceBefore() == null ? 0L : result.sourceBalanceBefore();
        long after = result.sourceBalanceAfter() == null ? 0L : result.sourceBalanceAfter();
        source.send("Balance: " + MoneyFormats.currency(before) + " → " + MoneyFormats.currency(after),
                MessageKind.INFO);
        source.send("Reason: " + reason, MessageKind.INFO);
    }

    public List<String> tabComplete(String command, CommandSource source, String[] arguments) {
        List<String> candidates;
        if (command.equalsIgnoreCase("balance") && arguments.length == 1) {
            candidates = lookup.suggestions();
        } else if (command.equalsIgnoreCase("pay") && arguments.length == 1) {
            candidates = lookup.suggestions().stream()
                    .filter(name -> !name.equalsIgnoreCase(source.name())).toList();
        } else if (command.equalsIgnoreCase("top")) {
            if (arguments.length == 1) {
                candidates = List.of("teams", "money", "kills");
            } else {
                return List.of();
            }
        } else if (command.equalsIgnoreCase("team") || command.equalsIgnoreCase("help")) {
            return List.of();
        } else if (command.equalsIgnoreCase("larp")) {
            if (arguments.length == 1) {
                candidates = new ArrayList<>();
                if (!authorizedActions(source).isEmpty()) {
                    candidates.add("money");
                }
                if (authorizer.isAllowed(source, MoneyAdminAction.KILL_MONEY)) {
                    candidates.add("killmoney");
                }
                if (authorizer.isAllowed(source, MoneyAdminAction.KILL_REWARD)) {
                    candidates.add("killreward");
                }
                if (authorizer.isAllowed(source, MoneyAdminAction.VISIBILITY)) {
                    candidates.add("visibility");
                }
                if (source.isConsole() || source.isPluginAdmin() || source.isServerOperator()) {
                    candidates.add("op");
                    candidates.add("deop");
                    candidates.add("ops");
                    candidates.add("capture");
                    candidates.add("spawn");
                    candidates.add("auction");
                    candidates.add("acehunt");
                    candidates.add("gladiators");
                    candidates.add("finale");
                }
                if (source.isConsole() || source.isServerOperator()) {
                    candidates.add("serverop");
                    candidates.add("serverdeop");
                    candidates.add("serverops");
                }
                if (teamCommands != null) {
                    candidates.addAll(teamCommands.tabComplete(source, arguments));
                }
            } else if (arguments[0].equalsIgnoreCase("capture") && captureCommands != null) {
                return captureCommands.tabComplete(source, arguments);
            } else if (arguments[0].equalsIgnoreCase("spawn") && spawnCommands != null) {
                return spawnCommands.tabComplete(source, arguments);
            } else if (arguments[0].equalsIgnoreCase("auction") && auctionCommands != null) {
                return auctionCommands.tabComplete(source, arguments);
            } else if (arguments[0].equalsIgnoreCase("acehunt") && aceHuntCommands != null) {
                return aceHuntCommands.tabComplete(source, arguments);
            } else if (arguments[0].equalsIgnoreCase("gladiators") && gladiatorCommands != null) {
                return gladiatorCommands.tabComplete(source, arguments);
            } else if (arguments[0].equalsIgnoreCase("finale") && finaleCommands != null) {
                return finaleCommands.tabComplete(source, arguments);
            } else if (arguments[0].equalsIgnoreCase("op")
                    || arguments[0].equalsIgnoreCase("deop")
                    || arguments[0].equalsIgnoreCase("serverop")
                    || arguments[0].equalsIgnoreCase("serverdeop")) {
                if (arguments.length == 2) {
                    candidates = lookup.suggestions();
                } else {
                    return List.of();
                }
            } else if (arguments[0].equalsIgnoreCase("money")) {
                if (arguments.length == 2) {
                    candidates = authorizedActions(source);
                } else if (arguments.length == 3
                        && adminAction(arguments[1]).map(action -> authorizer.isAllowed(source, action)).orElse(false)) {
                    candidates = lookup.suggestions();
                } else {
                    return List.of();
                }
            } else if (arguments[0].equalsIgnoreCase("killmoney")) {
                candidates = killMoneyTab(arguments);
            } else if (arguments[0].equalsIgnoreCase("killreward") && arguments.length == 2) {
                candidates = List.of("set");
            } else if (arguments[0].equalsIgnoreCase("visibility")) {
                if (arguments.length == 2) {
                    candidates = VISIBILITY_SCOPES;
                } else if (arguments.length == 3 && arguments[1].equalsIgnoreCase("player")) {
                    candidates = lookup.suggestions();
                } else if (arguments.length == (arguments[1].equalsIgnoreCase("player") ? 4 : 3)) {
                    candidates = List.of("show", "hide");
                } else {
                    return List.of();
                }
            } else if (teamCommands != null) {
                return teamCommands.tabComplete(source, arguments);
            } else {
                return List.of();
            }
        } else {
            return List.of();
        }
        String prefix = arguments[arguments.length - 1].toLowerCase(Locale.ROOT);
        return candidates.stream().filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix)).sorted().toList();
    }

    private List<String> killMoneyTab(String[] arguments) {
        if (arguments.length == 2) {
            return List.of("global", "event", "player", "status");
        }
        if (arguments.length == 3 && arguments[1].equalsIgnoreCase("global")) {
            return List.of("on", "off");
        }
        if (arguments.length == 4 && arguments[1].equalsIgnoreCase("event")) {
            return List.of("on", "off", "add", "remove", "clear");
        }
        if (arguments.length == 5 && arguments[1].equalsIgnoreCase("event")
                && (arguments[3].equalsIgnoreCase("add") || arguments[3].equalsIgnoreCase("remove"))) {
            return lookup.suggestions();
        }
        if (arguments.length == 3 && arguments[1].equalsIgnoreCase("player")) {
            return lookup.suggestions();
        }
        if (arguments.length == 4 && arguments[1].equalsIgnoreCase("player")) {
            return List.of("on", "off", "clear");
        }
        return List.of();
    }

    private boolean allowed(CommandSource source, MoneyAdminAction action) {
        if (authorizer.isAllowed(source, action)) {
            return true;
        }
        source.send("You are not authorized to perform that action.", MessageKind.ERROR);
        return false;
    }

    private List<String> authorizedActions(CommandSource source) {
        List<String> values = new java.util.ArrayList<>();
        if (authorizer.isAllowed(source, MoneyAdminAction.MONEY_GIVE)) {
            values.add("give");
        }
        if (authorizer.isAllowed(source, MoneyAdminAction.MONEY_TAKE)) {
            values.add("take");
        }
        if (authorizer.isAllowed(source, MoneyAdminAction.MONEY_SET)) {
            values.add("set");
        }
        return values;
    }

    private static Optional<MoneyAdminAction> adminAction(String operation) {
        return switch (operation.toLowerCase(Locale.ROOT)) {
            case "give" -> Optional.of(MoneyAdminAction.MONEY_GIVE);
            case "take" -> Optional.of(MoneyAdminAction.MONEY_TAKE);
            case "set" -> Optional.of(MoneyAdminAction.MONEY_SET);
            default -> Optional.empty();
        };
    }

    private void handleAdminFailure(CommandSource source, TransactionResult result, boolean set) {
        switch (result.status()) {
            case INSUFFICIENT_FUNDS -> source.send(
                    "That wallet only has "
                            + MoneyFormats.currency(result.sourceBalanceBefore() == null
                                    ? 0L : result.sourceBalanceBefore()) + ".",
                    MessageKind.ERROR);
            case INVALID_AMOUNT -> source.send(set ? "Balance must be a non-negative whole dollar amount."
                    : "Amounts must be positive whole dollars.", MessageKind.ERROR);
            case WALLET_NOT_FOUND -> source.send("That player does not have a registered wallet.", MessageKind.ERROR);
            case STORAGE_FAILURE -> {
                errorLogger.accept("Admin money transaction " + result.transactionId() + " failed to persist");
                source.send("The money change could not be saved. Please contact an admin.", MessageKind.ERROR);
            }
            default -> source.send("The money change could not be completed: " + result.failureReason(),
                    MessageKind.ERROR);
        }
    }

    private WalletAccount account(UUID playerId, CommandSource source) {
        try {
            Optional<WalletAccount> account = money.account(playerId);
            if (account.isEmpty()) {
                source.send(source.playerId().filter(playerId::equals).isPresent()
                        ? "You do not have a wallet. Sign up for an account first."
                        : "That player does not have a registered wallet.", MessageKind.ERROR);
                return null;
            }
            return account.orElseThrow();
        } catch (IOException exception) {
            errorLogger.accept("Could not load wallet " + playerId + ": " + exception.getMessage());
            source.send("The wallet could not be loaded. Please contact an admin.", MessageKind.ERROR);
            return null;
        }
    }

    private PlayerLookupResult lookup(String username, CommandSource source) {
        PlayerLookupResult result = lookup.resolve(username);
        switch (result.status()) {
            case FOUND -> {
                return result;
            }
            case AMBIGUOUS -> source.send("That name matches multiple registered wallets. Please contact an admin.",
                    MessageKind.ERROR);
            case STORAGE_FAILURE -> {
                errorLogger.accept("Storage failure while resolving username " + username);
                source.send("Player lookup could not be completed. Please contact an admin.", MessageKind.ERROR);
            }
            case NOT_FOUND -> source.send("That player does not have a registered wallet.", MessageKind.ERROR);
        }
        return null;
    }

    private void handlePaymentFailure(CommandSource source, TransactionResult result) {
        switch (result.status()) {
            case INSUFFICIENT_FUNDS -> source.send(
                    "You only have "
                            + MoneyFormats.currency(result.sourceBalanceBefore() == null
                                    ? 0L : result.sourceBalanceBefore()) + ".",
                    MessageKind.ERROR);
            case SAME_WALLET -> source.send("You cannot pay yourself.", MessageKind.ERROR);
            case WALLET_NOT_FOUND -> source.send("That player does not have a registered wallet.", MessageKind.ERROR);
            case INVALID_AMOUNT -> source.send("Amounts must be positive whole dollars.", MessageKind.ERROR);
            case STORAGE_FAILURE -> {
                errorLogger.accept("Payment transaction " + result.transactionId() + " failed to persist");
                source.send("The payment could not be saved. Please contact an admin.", MessageKind.ERROR);
            }
            default -> source.send("The payment could not be completed.", MessageKind.ERROR);
        }
    }

    private static Long parsePositiveAmount(String value) {
        if (!value.matches("[0-9]+")) {
            return null;
        }
        try {
            long amount = Long.parseLong(value);
            return amount > 0 ? amount : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static Long parseAmount(String value, boolean zeroAllowed) {
        if (!value.matches("[0-9]+")) {
            return null;
        }
        try {
            long amount = Long.parseLong(value);
            return amount > 0 || (zeroAllowed && amount == 0) ? amount : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static @Nullable Boolean parseOnOff(String value) {
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "on", "true", "yes" -> true;
            case "off", "false", "no" -> false;
            default -> null;
        };
    }

    private static @Nullable Integer parseTier(String value) {
        if (!value.matches("[1-4]")) {
            return null;
        }
        return Integer.parseInt(value);
    }

    private static String joinReason(String[] arguments, int fromIndex) {
        if (arguments.length <= fromIndex) {
            return "";
        }
        return String.join(" ", java.util.Arrays.copyOfRange(arguments, fromIndex, arguments.length)).trim();
    }

    private record TeamStanding(String name, long wealth) {
    }
}
