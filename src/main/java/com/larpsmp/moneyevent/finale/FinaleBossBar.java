package com.larpsmp.moneyevent.finale;

import java.util.Objects;
import java.util.Optional;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Server-wide finale boss bar: phase name plus the intermission countdown.
 */
public final class FinaleBossBar {

    private final FinaleService service;
    private @Nullable BossBar bossBar;

    public FinaleBossBar(FinaleService service) {
        this.service = Objects.requireNonNull(service, "service");
    }

    public void refresh() {
        Optional<FinaleSession> sessionOpt = service.activeSession();
        if (sessionOpt.isEmpty() || !sessionOpt.get().phase().isLive()) {
            clear();
            return;
        }
        FinaleSession session = sessionOpt.get();
        Component title = buildTitle(session);
        float progress = progressFor(session);
        BossBar.Color color = switch (session.phase()) {
            case STAGE_ONE, STAGE_TWO -> BossBar.Color.RED;
            case INTERMISSION_ONE, INTERMISSION_TWO -> BossBar.Color.YELLOW;
            case EGG_ESCAPE -> BossBar.Color.PURPLE;
            default -> BossBar.Color.WHITE;
        };
        if (bossBar == null) {
            bossBar = BossBar.bossBar(title, progress, color, BossBar.Overlay.PROGRESS);
        } else {
            bossBar.name(title);
            bossBar.progress(progress);
            bossBar.color(color);
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.showBossBar(bossBar);
        }
    }

    public void clear() {
        if (bossBar == null) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.hideBossBar(bossBar);
        }
        bossBar = null;
    }

    public void showTo(Player player) {
        if (bossBar != null && player != null) {
            player.showBossBar(bossBar);
        }
    }

    private Component buildTitle(FinaleSession session) {
        String label = switch (session.phase()) {
            case STAGE_ONE -> "Stage 1";
            case STAGE_TWO -> "Stage 2";
            case INTERMISSION_ONE, INTERMISSION_TWO -> "Intermission";
            case EGG_ESCAPE -> "Egg Escape";
            default -> session.phase().name();
        };
        StringBuilder body = new StringBuilder("Finale: ").append(label);
        if (session.paused()) {
            body.append(" (paused)");
        }
        service.intermissionSecondsRemaining().ifPresent(seconds ->
                body.append(" — ").append(formatSeconds(seconds)));
        service.captureStatus().ifPresent(status ->
                body.append(" — Point ").append(status.pointNumber())
                        .append(' ').append(status.percent()).append('%'));
        service.eggStatus().ifPresent(status -> {
            body.append(" — Egg ").append(Math.max(status.eggIndex(), status.deliveredCount()))
                    .append('/').append(5).append(" (").append(status.deliveredCount()).append(" done)");
            if (status.carried() && status.carrierName() != null) {
                body.append(" — ").append(status.carrierName())
                        .append(' ').append(formatSeconds(status.secondsLeft()));
            }
        });
        return Component.text(body.toString(), NamedTextColor.GOLD);
    }

    private float progressFor(FinaleSession session) {
        if (session.phase().isCaptureStage()) {
            Optional<FinaleService.CaptureStatus> status = service.captureStatus();
            if (status.isPresent()) {
                return Math.max(0.0f, Math.min(1.0f, status.get().percent() / 100.0f));
            }
            return 0.0f;
        }
        if (session.phase() == FinalePhase.EGG_ESCAPE) {
            return service.eggStatus()
                    .filter(FinaleService.EggStatus::carried)
                    .map(FinaleService.EggStatus::timerFraction)
                    .orElse(1.0f);
        }
        if (!session.phase().isIntermission()) {
            return 1.0f;
        }
        int total = Math.max(1, service.config().intermissionSeconds());
        long remaining = service.intermissionSecondsRemaining().orElse((long) total);
        return Math.max(0.0f, Math.min(1.0f, (float) remaining / (float) total));
    }

    private static String formatSeconds(long totalSeconds) {
        long minutes = totalSeconds / 60;
        long seconds = totalSeconds % 60;
        return String.format("%d:%02d", minutes, seconds);
    }
}
