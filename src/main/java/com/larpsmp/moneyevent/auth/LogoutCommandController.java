package com.larpsmp.moneyevent.auth;

import com.larpsmp.moneyevent.playerstate.AccountSession;
import com.larpsmp.moneyevent.playerstate.AccountSessionManager;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/**
 * {@code /logout} — ends remember-me trust for the player's current account + Minecraft profile,
 * then disconnects them so the next join requires a password (or signup) again.
 */
public final class LogoutCommandController implements CommandExecutor {

    private final Plugin plugin;
    private final AccountSessionManager accountSessions;
    private final RememberSessionRepository rememberSessions;
    private final ExecutorService executor;
    private final Logger logger;

    public LogoutCommandController(
            Plugin plugin,
            AccountSessionManager accountSessions,
            RememberSessionRepository rememberSessions,
            ExecutorService executor,
            Logger logger
    ) {
        this.plugin = plugin;
        this.accountSessions = accountSessions;
        this.rememberSessions = rememberSessions;
        this.executor = executor;
        this.logger = logger;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] arguments) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players can log out.", NamedTextColor.RED));
            return true;
        }

        UUID profileId = player.getUniqueId();
        AccountSession session = accountSessions.findByMinecraftUuid(profileId).orElse(null);
        if (session == null) {
            player.sendMessage(Component.text("You are not signed in.", NamedTextColor.RED));
            return true;
        }

        UUID accountId = session.accountId();
        // Revoke off the main thread (DB write), then disconnect back on the main thread.
        executor.execute(() -> {
            try {
                rememberSessions.revokeForProfile(accountId, profileId, RememberSessionRepository.REASON_LOGOUT);
            } catch (Exception exception) {
                logger.log(Level.WARNING, "Failed to revoke remember-me session on /logout for account "
                        + accountId + " (minecraftUuid=" + profileId + ")", exception);
            }
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    player.kick(Component.text(
                            "Logged out. You'll need to sign in again next time.", NamedTextColor.YELLOW));
                }
            });
        });
        return true;
    }
}
