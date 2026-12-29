package com.larpsmp.moneyevent.finale;

import com.larpsmp.moneyevent.team.Team;
import com.larpsmp.moneyevent.team.TeamMember;
import com.larpsmp.moneyevent.team.TeamService;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;

/**
 * Day 5 finale lifecycle: start/stop, intermissions, pause/resume, skip-stage, restart resume, and
 * safe restore of pre-finale bodies. Stage objective logic (FN-C) and the egg escape (FN-D) attach
 * to the phase hooks this class exposes.
 *
 * <p>Thread model: all mutations happen under {@code lock}. Admin commands and the 1s tick run on
 * the Bukkit main thread; world side effects are delegated to {@link FinaleWorldActions}.
 */
public final class FinaleService {

    private final Object lock = new Object();
    private final JdbcFinaleRepository repository;
    private final TeamService teams;
    private final Clock clock;
    private final Consumer<String> errorLogger;
    private FinaleWorldActions world = FinaleWorldActions.NOOP;
    private BooleanSupplier otherEventLive = () -> false;

    private FinaleConfig config;
    private @Nullable FinaleSession activeSession;

    public FinaleService(
            FinaleConfig config,
            JdbcFinaleRepository repository,
            TeamService teams,
            Consumer<String> errorLogger
    ) {
        this(config, repository, teams, Clock.systemUTC(), errorLogger);
    }

    public FinaleService(
            FinaleConfig config,
            JdbcFinaleRepository repository,
            TeamService teams,
            Clock clock,
            Consumer<String> errorLogger
    ) {
        this.config = Objects.requireNonNull(config, "config");
        this.repository = Objects.requireNonNull(repository, "repository");
        this.teams = Objects.requireNonNull(teams, "teams");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.errorLogger = Objects.requireNonNull(errorLogger, "errorLogger");
    }

    public void setWorldActions(FinaleWorldActions world) {
        this.world = Objects.requireNonNull(world, "world");
    }

    public void setOtherEventLiveGuard(BooleanSupplier otherEventLive) {
        this.otherEventLive = Objects.requireNonNull(otherEventLive, "otherEventLive");
    }

    public FinaleConfig config() {
        return config;
    }

    public void replaceConfig(FinaleConfig updated) {
        synchronized (lock) {
            this.config = Objects.requireNonNull(updated, "updated");
        }
    }

    public Optional<FinaleSession> activeSession() {
        synchronized (lock) {
            return Optional.ofNullable(activeSession);
        }
    }

    /** True while the finale is running; blocks capture / Ace Hunt / Gladiators and vice versa. */
    public boolean isLive() {
        synchronized (lock) {
            return activeSession != null && activeSession.phase().isLive();
        }
    }

    /** Frozen pre-finale body, used by the player-state autosave freeze hook. */
    public Optional<FinaleBodySnapshot> frozenBody(UUID accountId) {
        synchronized (lock) {
            if (activeSession == null || !activeSession.phase().isLive()) {
                return Optional.empty();
            }
            return activeSession.bodySnapshot(accountId);
        }
    }

    public void restoreFromDatabase() {
        synchronized (lock) {
            try {
                Optional<UUID> activeId = repository.loadActiveSessionId();
                if (activeId.isEmpty()) {
                    activeSession = null;
                    return;
                }
                Optional<FinaleSession> loaded = repository.findSession(activeId.get());
                if (loaded.isEmpty()) {
                    repository.setRuntime(null, clock.instant());
                    activeSession = null;
                    return;
                }
                FinaleSession session = loaded.get();
                if (session.phase() == FinalePhase.ENDED) {
                    // A previous stop was interrupted before restore finished: retry now.
                    activeSession = session;
                    if (restoreAll(session)) {
                        repository.setRuntime(null, clock.instant());
                        activeSession = null;
                    }
                    return;
                }
                // Live session resumes in place. Intermission deadlines are absolute, so timers
                // continue from wall-clock after a restart.
                activeSession = session;
            } catch (SQLException exception) {
                errorLogger.accept("Failed to restore finale: " + exception.getMessage());
                activeSession = null;
            }
        }
    }

    public AdminResult start() {
        synchronized (lock) {
            if (activeSession != null && activeSession.phase().isLive()) {
                return AdminResult.error("The finale is already running.");
            }
            if (otherEventLive.getAsBoolean()) {
                return AdminResult.error("Another event is live. Stop it before starting the finale.");
            }
            List<String> missing = new ArrayList<>();
            if (!config.hasWorld()) {
                missing.add("world (/larp finale define world <name>)");
            }
            if (!config.competitorSpawn().isDefined()) {
                missing.add("competitor spawn (/larp finale define spawn)");
            }
            if (!missing.isEmpty()) {
                return AdminResult.error("Finale config incomplete: " + String.join("; ", missing) + ".");
            }
            if (!world.isWorldLoaded(config.worldName())) {
                return AdminResult.error("Finale world '" + config.worldName() + "' is not loaded.");
            }

            activeSession = null;
            Instant now = clock.instant();
            FinaleSession session = FinaleSession.create(UUID.randomUUID(), now);
            List<UUID> competitors = allCompetitors();
            for (UUID accountId : competitors) {
                session.putParticipant(accountId, FinaleParticipantState.ACTIVE);
            }

            try {
                repository.upsertSession(session);
                for (UUID accountId : competitors) {
                    repository.upsertParticipant(session.sessionId(), accountId, FinaleParticipantState.ACTIVE);
                }
                repository.setRuntime(session.sessionId(), now);
            } catch (SQLException exception) {
                errorLogger.accept("Failed to start finale: " + exception.getMessage());
                return AdminResult.error("Failed to start finale: " + exception.getMessage());
            }

            activeSession = session;
            int pulled = 0;
            for (UUID accountId : competitors) {
                if (world.isOnline(accountId) && ensureSnapshot(session, accountId)) {
                    pullIn(accountId);
                    pulled++;
                }
            }
            world.broadcast(config.messages().started());
            int deferred = competitors.size() - pulled;
            return AdminResult.ok("Finale started (STAGE_ONE). " + pulled
                    + " online competitor(s) pulled in"
                    + (deferred > 0 ? "; " + deferred + " will be pulled in on next login." : "."));
        }
    }

    public AdminResult stop() {
        synchronized (lock) {
            if (activeSession == null || !activeSession.phase().isLive()) {
                return AdminResult.error("No live finale session.");
            }
            FinaleSession session = activeSession;
            Instant now = clock.instant();
            boolean allRestored = endAndRestore(session, now, true);
            if (allRestored) {
                return AdminResult.ok("Finale stopped. All bodies restored.");
            }
            return AdminResult.ok("Finale stopped. Some bodies could not be restored yet; see "
                    + "/larp finale status. They retry on next enable.");
        }
    }

    public AdminResult pause() {
        synchronized (lock) {
            if (activeSession == null || !activeSession.phase().isLive()) {
                return AdminResult.error("No live finale session.");
            }
            FinaleSession session = activeSession;
            if (session.paused()) {
                return AdminResult.ok("Finale is already paused.");
            }
            Instant now = clock.instant();
            session.setPaused(true);
            if (session.phase().isIntermission() && session.intermissionDeadline() != null) {
                long remaining = Math.max(0L,
                        session.intermissionDeadline().toEpochMilli() - now.toEpochMilli());
                session.setIntermissionRemainingMillis(remaining);
                session.setIntermissionDeadline(null);
            }
            session.touch(now);
            persist(session);
            world.broadcast(config.messages().paused());
            return AdminResult.ok("Finale paused.");
        }
    }

    public AdminResult resume() {
        synchronized (lock) {
            if (activeSession == null || !activeSession.phase().isLive()) {
                return AdminResult.error("No live finale session.");
            }
            FinaleSession session = activeSession;
            if (!session.paused()) {
                return AdminResult.ok("Finale is not paused.");
            }
            Instant now = clock.instant();
            session.setPaused(false);
            if (session.phase().isIntermission() && session.intermissionRemainingMillis() != null) {
                session.setIntermissionDeadline(now.plusMillis(session.intermissionRemainingMillis()));
                session.setIntermissionRemainingMillis(null);
            }
            session.touch(now);
            persist(session);
            world.broadcast(config.messages().resumed());
            return AdminResult.ok("Finale resumed.");
        }
    }

    public AdminResult skipStage() {
        synchronized (lock) {
            if (activeSession == null || !activeSession.phase().isLive()) {
                return AdminResult.error("No live finale session.");
            }
            FinaleSession session = activeSession;
            FinalePhase from = session.phase();
            advancePhase(session, clock.instant());
            return AdminResult.ok("Skipped " + from + " → " + session.phase() + ".");
        }
    }

    /** Called once per second by the tick task to expire intermissions. */
    public void tick() {
        synchronized (lock) {
            if (activeSession == null || !activeSession.phase().isLive()) {
                return;
            }
            FinaleSession session = activeSession;
            if (session.paused()) {
                return;
            }
            if (session.phase().isIntermission() && session.intermissionDeadline() != null
                    && !clock.instant().isBefore(session.intermissionDeadline())) {
                advancePhase(session, clock.instant());
            }
        }
    }

    /**
     * Late-join / reconnect handling for a competitor while the finale is live.
     */
    public void onPlayerJoin(UUID accountId) {
        synchronized (lock) {
            if (activeSession == null || !activeSession.phase().isLive()) {
                return;
            }
            FinaleSession session = activeSession;
            if (!session.isParticipant(accountId)) {
                return;
            }
            if (session.participantState(accountId) == FinaleParticipantState.SPECTATING_FINALE) {
                // Delivered an egg (FN-D): stays a spectator, not restored mid-event.
                return;
            }
            if (session.hasSnapshot(accountId)) {
                // Reconnect: back to finale spawn with a cleared shell; never overwrite the snapshot.
                world.clearInventory(accountId);
                world.setSurvival(accountId);
                world.teleport(accountId, config.competitorSpawn());
                return;
            }
            // First sighting this session: snapshot once, then pull in.
            if (ensureSnapshot(session, accountId)) {
                pullIn(accountId);
            }
        }
    }

    /** Seconds left in the current intermission, if one is running and not paused. */
    public Optional<Long> intermissionSecondsRemaining() {
        synchronized (lock) {
            if (activeSession == null || !activeSession.phase().isIntermission()) {
                return Optional.empty();
            }
            FinaleSession session = activeSession;
            if (session.paused() && session.intermissionRemainingMillis() != null) {
                return Optional.of(Math.max(0L, session.intermissionRemainingMillis() / 1000L));
            }
            if (session.intermissionDeadline() != null) {
                long millis = session.intermissionDeadline().toEpochMilli() - clock.instant().toEpochMilli();
                return Optional.of(Math.max(0L, millis / 1000L));
            }
            return Optional.empty();
        }
    }

    // --- internals ---

    private void advancePhase(FinaleSession session, Instant now) {
        FinalePhase next = session.phase().next();
        if (next == FinalePhase.ENDED) {
            endAndRestore(session, now, true);
            return;
        }
        if (next.isIntermission()) {
            session.setPhase(next, now);
            session.setPaused(false);
            session.setIntermissionRemainingMillis(null);
            session.setIntermissionDeadline(now.plus(config.intermissionDuration()));
            persist(session);
            world.broadcast(config.messages().intermissionBegan()
                    .replace("{seconds}", String.valueOf(config.intermissionSeconds())));
            return;
        }
        // A capture stage (or the egg-escape placeholder).
        session.setPhase(next, now);
        session.setIntermissionDeadline(null);
        session.setIntermissionRemainingMillis(null);
        if (next.isCaptureStage()) {
            session.setStage(next.stageNumber());
        }
        persist(session);
        world.broadcast(config.messages().stageBegan());
    }

    private boolean endAndRestore(FinaleSession session, Instant now, boolean broadcast) {
        boolean allRestored = restoreAll(session);
        session.end(now);
        persist(session);
        try {
            if (allRestored) {
                repository.setRuntime(null, now);
            }
            // On partial failure keep runtime pointing at the ended session so enable retries.
        } catch (SQLException exception) {
            errorLogger.accept("Failed to clear finale runtime: " + exception.getMessage());
        }
        if (broadcast) {
            world.broadcast(config.messages().stopped());
        }
        activeSession = allRestored ? null : session;
        return allRestored;
    }

    private boolean restoreAll(FinaleSession session) {
        boolean ok = true;
        for (FinaleBodySnapshot snapshot : session.bodySnapshots().values()) {
            boolean restored = world.restoreBody(snapshot);
            world.clearFinaleEffects(snapshot.accountId());
            if (restored) {
                session.clearRestoreFailure(snapshot.accountId());
            } else {
                session.recordRestoreFailure(snapshot.accountId());
                errorLogger.accept("Finale could not restore body for account " + snapshot.accountId()
                        + " — kept for retry on next enable.");
                ok = false;
            }
        }
        return ok;
    }

    /** Clears the live shell and teleports an online competitor to the finale spawn. */
    private void pullIn(UUID accountId) {
        world.clearInventory(accountId);
        world.setSurvival(accountId);
        world.healFully(accountId);
        world.teleport(accountId, config.competitorSpawn());
    }

    /**
     * Ensures a durable snapshot exists before the live body is touched. Never overwrites an
     * existing snapshot for this session.
     *
     * @return false when no durable snapshot could be stored (do not clear the inventory)
     */
    private boolean ensureSnapshot(FinaleSession session, UUID accountId) {
        if (session.hasSnapshot(accountId)) {
            return true;
        }
        Optional<FinaleBodySnapshot> snapshot = world.captureBody(accountId);
        if (snapshot.isEmpty()) {
            return false;
        }
        try {
            repository.upsertBodySnapshot(session.sessionId(), snapshot.get());
        } catch (SQLException exception) {
            errorLogger.accept("Finale snapshot persist failed for " + accountId + ": "
                    + exception.getMessage());
            return false;
        }
        session.putBodySnapshot(snapshot.get());
        return true;
    }

    private List<UUID> allCompetitors() {
        Set<UUID> ids = new LinkedHashSet<>();
        for (Team team : teams.listTeams()) {
            for (TeamMember member : teams.competitorsOf(team.id())) {
                ids.add(member.accountId());
            }
        }
        return new ArrayList<>(ids);
    }

    private void persist(FinaleSession session) {
        try {
            repository.upsertSession(session);
        } catch (SQLException exception) {
            errorLogger.accept("Finale session persist failed: " + exception.getMessage());
        }
    }

    public record AdminResult(boolean success, String message) {
        public static AdminResult ok(String message) {
            return new AdminResult(true, message);
        }

        public static AdminResult error(String message) {
            return new AdminResult(false, message);
        }
    }
}
