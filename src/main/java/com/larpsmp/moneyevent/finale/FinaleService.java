package com.larpsmp.moneyevent.finale;

import com.larpsmp.moneyevent.capture.CaptureAdvantage;
import com.larpsmp.moneyevent.capture.CaptureConfig;
import com.larpsmp.moneyevent.capture.CaptureProgressEngine;
import com.larpsmp.moneyevent.capture.CaptureProgressState;
import com.larpsmp.moneyevent.team.Team;
import com.larpsmp.moneyevent.team.TeamMember;
import com.larpsmp.moneyevent.team.TeamService;
import com.larpsmp.moneyevent.wallet.EconomyRules;
import com.larpsmp.moneyevent.wallet.FinaleKitPurchaseResult;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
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
    private KitDebit kitDebit = (sessionId, accountId, lifeId, price) ->
            FinaleKitPurchaseResult.storageFailure("Kit debit not wired.");

    private FinaleConfig config;
    private @Nullable FinaleSession activeSession;
    /** Participants between death and respawn this session; in-memory, main-thread only. */
    private final Set<UUID> awaitingRespawn = new HashSet<>();
    private @Nullable FinaleKit cachedKit;
    private boolean kitLoaded;

    /** Seam for the idempotent kit debit so the service stays unit-testable without a live economy. */
    @FunctionalInterface
    public interface KitDebit {
        FinaleKitPurchaseResult debit(String sessionId, UUID accountId, UUID lifeId, long price);
    }

    // FN-C capture stages. The daily capture progress engine is reused with a duration-scaled config.
    private @Nullable CaptureProgressEngine captureEngine;
    private long captureReferenceFullMillis = 1L;
    private FinaleOccupancyScanner occupancy = pointIndex -> CaptureAdvantage.fromHeadcounts(Map.of());
    private FinaleCaptureReward captureReward = (externalId, teamId) -> false;

    /** Scan the active finale capture point; the Bukkit impl wraps {@code CaptureOccupancyScanner}. */
    @FunctionalInterface
    public interface FinaleOccupancyScanner {
        CaptureAdvantage scan(int pointIndex);
    }

    /** Idempotent $50 capture payout; the Bukkit impl calls {@code MoneyService.processCaptureReward}. */
    @FunctionalInterface
    public interface FinaleCaptureReward {
        boolean pay(String externalId, UUID winningTeamId);
    }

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

    public void setKitDebit(KitDebit kitDebit) {
        this.kitDebit = Objects.requireNonNull(kitDebit, "kitDebit");
    }

    /**
     * Wires the capture-stage engine (built from a duration-scaled capture config), the occupancy
     * scanner, and the $50 payout. Required before capture stages can make progress.
     */
    public void setCaptureSupport(
            CaptureConfig scaledConfig, FinaleOccupancyScanner occupancy, FinaleCaptureReward reward) {
        Objects.requireNonNull(scaledConfig, "scaledConfig");
        synchronized (lock) {
            this.captureEngine = new CaptureProgressEngine(scaledConfig);
            this.captureReferenceFullMillis = Math.max(1L, scaledConfig.fullCaptureMillis(1));
            this.occupancy = Objects.requireNonNull(occupancy, "occupancy");
            this.captureReward = Objects.requireNonNull(reward, "reward");
        }
    }

    /**
     * Scales a daily capture config's advantage durations by {@code multiplier} (finale runs faster),
     * keeping decay/height semantics. Probes advantages 1..4 (teams are few) to rebuild the table.
     */
    public static CaptureConfig scaleCaptureConfig(CaptureConfig daily, int multiplier) {
        Objects.requireNonNull(daily, "daily");
        int factor = Math.max(1, multiplier);
        Map<Integer, Integer> scaled = new LinkedHashMap<>();
        for (int advantage = 1; advantage <= 4; advantage++) {
            long fullSeconds = Math.round(daily.fullCaptureMillis(advantage) / 1000.0);
            scaled.put(advantage, (int) Math.max(1, Math.round((double) fullSeconds / factor)));
        }
        return new CaptureConfig(
                daily.tickSeconds(),
                daily.heightBlocks(),
                daily.tempBlockSeconds(),
                daily.tempBlockDecaySeconds(),
                daily.capturesPerDay(),
                daily.decayMultiplier(),
                scaled,
                List.of(),
                daily.messages());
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
                // continue from wall-clock after a restart; a capture stage resumes its point/progress.
                activeSession = session;
                if (session.phase().isCaptureStage() && session.capturePointIndex() < 0) {
                    session.openCapturePoint(0);
                    persist(session);
                }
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
            awaitingRespawn.clear();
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
                    beginLife(session, accountId);
                    pulled++;
                }
            }
            world.broadcast(config.messages().started());
            openCapturePoint(session, 0);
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
            } else if (session.phase().isCaptureStage() && captureEngine != null) {
                captureTickOnce(session);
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
                if (session.currentLife(accountId).isEmpty()) {
                    beginLife(session, accountId);
                }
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

    // --- FN-B: combat, respawn, kits ---

    /** Primes the saved-kit cache from the database (called once at enable). */
    public void loadKit() {
        synchronized (lock) {
            ensureKitLoaded();
        }
    }

    /** True when there is a saved finale kit to sell. */
    public boolean hasKit() {
        synchronized (lock) {
            ensureKitLoaded();
            return cachedKit != null && !cachedKit.isEmpty();
        }
    }

    public FinaleSpawnPoint competitorSpawn() {
        return config.competitorSpawn();
    }

    public int spawnProtectionSeconds() {
        return config.spawnProtectionSeconds();
    }

    /** True when this account is a live, non-spectator finale fighter who is not awaiting respawn. */
    public boolean isActiveFighter(UUID accountId) {
        synchronized (lock) {
            return activeSession != null
                    && activeSession.phase().isLive()
                    && activeSession.isParticipant(accountId)
                    && activeSession.participantState(accountId) == FinaleParticipantState.ACTIVE
                    && !awaitingRespawn.contains(accountId);
        }
    }

    /** Admin saves the finale kit from their own inventory. */
    public AdminResult saveKit(UUID adminAccountId) {
        Optional<FinaleKit> captured = world.captureKit(adminAccountId);
        if (captured.isEmpty()) {
            return AdminResult.error(
                    "Your inventory is empty (or you are offline); nothing to save as the finale kit.");
        }
        try {
            repository.upsertKit(captured.get());
        } catch (SQLException exception) {
            errorLogger.accept("Failed to save finale kit: " + exception.getMessage());
            return AdminResult.error("Failed to save finale kit: " + exception.getMessage());
        }
        synchronized (lock) {
            cachedKit = captured.get();
            kitLoaded = true;
        }
        return AdminResult.ok("Finale kit saved from your inventory.");
    }

    /** Records that a live fighter has died; blocks kit purchase until they respawn. */
    public void onDeath(UUID accountId) {
        synchronized (lock) {
            if (activeSession != null && activeSession.phase().isLive()
                    && activeSession.isParticipant(accountId)
                    && activeSession.participantState(accountId) == FinaleParticipantState.ACTIVE) {
                awaitingRespawn.add(accountId);
            }
        }
    }

    /**
     * Handles a live fighter's respawn: mints a fresh life (re-enabling one kit purchase) and returns
     * the finale spawn for the caller to apply. Empty when the account is not an active fighter.
     */
    public Optional<FinaleSpawnPoint> onRespawn(UUID accountId) {
        synchronized (lock) {
            if (activeSession == null || !activeSession.phase().isLive()) {
                return Optional.empty();
            }
            FinaleSession session = activeSession;
            if (!session.isParticipant(accountId)
                    || session.participantState(accountId) != FinaleParticipantState.ACTIVE) {
                return Optional.empty();
            }
            awaitingRespawn.remove(accountId);
            beginLife(session, accountId);
            return Optional.of(config.competitorSpawn());
        }
    }

    /** Buys the finale kit for the current life, once. */
    public KitPurchaseOutcome purchaseKit(UUID accountId) {
        synchronized (lock) {
            if (activeSession == null || !activeSession.phase().isLive()) {
                return KitPurchaseOutcome.refused("No finale is running.");
            }
            FinaleSession session = activeSession;
            if (!session.isParticipant(accountId)
                    || session.participantState(accountId) != FinaleParticipantState.ACTIVE) {
                return KitPurchaseOutcome.refused("Only active finale fighters can buy the kit.");
            }
            if (awaitingRespawn.contains(accountId)) {
                return KitPurchaseOutcome.refused("Respawn before buying the kit.");
            }
            Optional<UUID> life = session.currentLife(accountId);
            if (life.isEmpty()) {
                return KitPurchaseOutcome.refused("No active life yet — rejoin the finale.");
            }
            ensureKitLoaded();
            if (cachedKit == null || cachedKit.isEmpty()) {
                return KitPurchaseOutcome.refused("No finale kit has been configured.");
            }
            FinaleKitPurchaseResult result = kitDebit.debit(
                    session.sessionId().toString(), accountId, life.get(), config.kitPrice());
            return switch (result.status()) {
                case PURCHASED -> {
                    world.applyKit(accountId, cachedKit);
                    yield KitPurchaseOutcome.purchased(
                            "Finale kit purchased. Balance: $" + result.balanceAfter() + ".");
                }
                case ALREADY_PURCHASED -> KitPurchaseOutcome.refused("You already bought the kit this life.");
                case INSUFFICIENT_FUNDS -> KitPurchaseOutcome.refused(result.message());
                case WALLET_NOT_FOUND -> KitPurchaseOutcome.refused("No wallet found for your account.");
                default -> KitPurchaseOutcome.refused("Kit purchase failed. Try again.");
            };
        }
    }

    private void beginLife(FinaleSession session, UUID accountId) {
        UUID lifeId = UUID.randomUUID();
        session.setCurrentLife(accountId, lifeId);
        try {
            repository.updateParticipantLife(session.sessionId(), accountId, lifeId);
        } catch (SQLException exception) {
            errorLogger.accept("Failed to persist finale life for " + accountId + ": "
                    + exception.getMessage());
        }
        offerKit(accountId);
    }

    private void offerKit(UUID accountId) {
        ensureKitLoaded();
        if (cachedKit == null || cachedKit.isEmpty()) {
            return;
        }
        world.send(accountId,
                "Finale kit available for $" + config.kitPrice() + " — buy it with /finale kit");
    }

    private void ensureKitLoaded() {
        if (kitLoaded) {
            return;
        }
        try {
            cachedKit = repository.findKit().orElse(null);
        } catch (SQLException exception) {
            errorLogger.accept("Failed to load finale kit: " + exception.getMessage());
            cachedKit = null;
        }
        kitLoaded = true;
    }

    // --- FN-C: capture stages ---

    /** Active capture point view for the boss bar, if a point is open in a capture stage. */
    public Optional<CaptureStatus> captureStatus() {
        synchronized (lock) {
            if (activeSession == null || !activeSession.phase().isCaptureStage()) {
                return Optional.empty();
            }
            FinaleSession session = activeSession;
            int idx = session.capturePointIndex();
            if (idx < 0 || captureReferenceFullMillis < 1) {
                return Optional.empty();
            }
            long progress = Math.min(session.captureProgressMillis(), captureReferenceFullMillis);
            int percent = (int) Math.floor((progress * 100.0) / captureReferenceFullMillis);
            return Optional.of(new CaptureStatus(idx + 1, percent, session.captureOwner()));
        }
    }

    private void captureTickOnce(FinaleSession session) {
        int idx = session.capturePointIndex();
        if (idx < 0 || idx >= FinaleRules.CAPTURE_POINT_COUNT) {
            return;
        }
        if (session.capturePending()) {
            tryPayAndAdvance(session);
            return;
        }
        CaptureAdvantage advantage = occupancy.scan(idx);
        CaptureProgressState state = new CaptureProgressState(
                session.captureOwner(),
                session.captureProgressMillis(),
                captureReferenceFullMillis,
                CaptureProgressState.parseAnnouncedThresholds(session.captureThresholds()));
        CaptureProgressEngine.TickResult result = captureEngine.tick(state, advantage, 1000L);
        session.setCaptureProgress(
                state.owningTeamId(), state.progressMillis(), state.announcedThresholdsCsv());
        for (int threshold : result.newlyAnnouncedThresholds()) {
            world.broadcast("[LarpSMP] Finale point " + (idx + 1) + ": " + threshold + "%");
        }
        if (result.completed()) {
            session.setCapturePending(true);
            tryPayAndAdvance(session);
            return;
        }
        persist(session);
    }

    private void tryPayAndAdvance(FinaleSession session) {
        UUID owner = session.captureOwner();
        int idx = session.capturePointIndex();
        if (owner == null) {
            session.setCapturePending(false);
            persist(session);
            return;
        }
        String externalId = "finale:" + session.sessionId() + ":s" + session.stage() + ":p" + (idx + 1);
        boolean paid = captureReward.pay(externalId, owner);
        if (!paid) {
            // Leave the point complete-pending at 100%; the next tick retries the same settlement id.
            persist(session);
            return;
        }
        world.broadcast("[LarpSMP] Finale point " + (idx + 1) + " captured — $"
                + EconomyRules.CAPTURE_REWARD + " to the team.");
        session.setCapturePending(false);
        if (idx < FinaleRules.CAPTURE_POINT_COUNT - 1) {
            openCapturePoint(session, idx + 1);
        } else {
            // Third point of the stage done → intermission (advancePhase clears capture state).
            advancePhase(session, clock.instant());
        }
    }

    private void openCapturePoint(FinaleSession session, int index) {
        session.openCapturePoint(index);
        persist(session);
        world.broadcast("[LarpSMP] Finale point " + (index + 1) + " is open! Capture it for $"
                + EconomyRules.CAPTURE_REWARD + ".");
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
            session.clearCapture();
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
            persist(session);
            world.broadcast(config.messages().stageBegan());
            openCapturePoint(session, 0);
        } else {
            // EGG_ESCAPE (FN-D) — no capture point active.
            session.clearCapture();
            persist(session);
            world.broadcast(config.messages().stageBegan());
        }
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
        awaitingRespawn.clear();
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

    public record CaptureStatus(int pointNumber, int percent, @Nullable UUID owningTeamId) {
    }

    public record KitPurchaseOutcome(boolean success, String message) {
        public static KitPurchaseOutcome purchased(String message) {
            return new KitPurchaseOutcome(true, message);
        }

        public static KitPurchaseOutcome refused(String message) {
            return new KitPurchaseOutcome(false, message);
        }
    }
}
