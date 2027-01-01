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
    /** Egg carry time left when the finale was paused (in memory; a restart while paused restarts the window). */
    private @Nullable Long eggCarryRemainingMillis;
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

    // FN-D egg escape. Carry window / team reward are read from config at enable (like capture speed).
    private int eggCarrySeconds = FinaleRules.DEFAULT_EGG_CARRY_SECONDS;
    private long eggTeamReward = FinaleRules.DEFAULT_EGG_TEAM_REWARD;
    private FinaleEggReward eggReward = (externalId, teamId, amount) -> false;

    /** Idempotent egg-delivery team reward; the Bukkit impl calls {@code processFinaleEggReward}. */
    @FunctionalInterface
    public interface FinaleEggReward {
        boolean pay(String externalId, UUID teamId, long amount);
    }

    /** Wires the egg carry window, team reward, and the idempotent payout (called once at enable). */
    public void setEggSupport(int carrySeconds, long teamReward, FinaleEggReward reward) {
        synchronized (lock) {
            this.eggCarrySeconds = Math.max(1, carrySeconds);
            this.eggTeamReward = Math.max(0L, teamReward);
            this.eggReward = Objects.requireNonNull(reward, "reward");
        }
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
            try {
                repository.setCaptureReferenceMillis(captureReferenceFullMillis);
            } catch (SQLException exception) {
                // The website then falls back to the default reference; the game is unaffected.
                errorLogger.accept("Failed to publish finale capture reference: " + exception.getMessage());
            }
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
                } else if (session.phase() == FinalePhase.EGG_ESCAPE) {
                    restoreEggEscape(session);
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
            // The finale runs capture points then the egg escape: refuse to start a map that would stall
            // half-way with players already pulled in and their gear cleared.
            for (int i = 0; i < FinaleRules.CAPTURE_POINT_COUNT; i++) {
                if (config.capturePoints().size() <= i || !config.capturePoints().get(i).isDefined()) {
                    missing.add("capture point " + (i + 1));
                }
            }
            for (int i = 0; i < FinaleRules.EGG_COUNT; i++) {
                if (config.eggSpawns().size() <= i || !config.eggSpawns().get(i).isDefined()) {
                    missing.add("egg spawn " + (i + 1));
                }
            }
            if (!config.portal().isDefined()) {
                missing.add("egg portal");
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
            if (session.eggState() == FinaleEggState.CARRIED && session.eggCarryDeadline() != null) {
                // The carry timer stops with the finale: keep what was left, put it back on resume.
                eggCarryRemainingMillis = Math.max(0L,
                        session.eggCarryDeadline().toEpochMilli() - now.toEpochMilli());
            }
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
            if (session.eggState() == FinaleEggState.CARRIED && session.eggCarrier() != null
                    && eggCarryRemainingMillis != null) {
                session.setEggCarried(session.eggCarrier(), now.plusMillis(eggCarryRemainingMillis));
            }
            eggCarryRemainingMillis = null;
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
            } else if (session.phase() == FinalePhase.EGG_ESCAPE) {
                eggTickOnce(session);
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
                // Delivered an egg (FN-D): stays a spectator, not restored mid-event. A relog resets the
                // game mode to whatever the server default is, so put the spectator mode back.
                world.setFinaleSpectator(accountId);
                return;
            }
            if (session.hasSnapshot(accountId)) {
                // Reconnect: back to finale spawn with a cleared shell; never overwrite the snapshot.
                world.clearInventory(accountId);
                world.setSurvival(accountId);
                world.teleport(accountId, config.competitorSpawn());
                // The shell was just cleared, so this is a fresh life: a fighter who quit while dead must not
                // stay locked out of the kit, and one who had already bought it may buy (and pay for) it again.
                awaitingRespawn.remove(accountId);
                beginLife(session, accountId);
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
                returnEggIfCarrier(activeSession, accountId, "the carrier died");
            }
        }
    }

    /** Carrier disconnect returns the egg to its spawn; the player is not spectated by that alone. */
    public void onPlayerQuit(UUID accountId) {
        synchronized (lock) {
            if (activeSession != null && activeSession.phase() == FinalePhase.EGG_ESCAPE) {
                returnEggIfCarrier(activeSession, accountId, "the carrier disconnected");
            }
        }
    }

    private void returnEggIfCarrier(FinaleSession session, UUID accountId, String reason) {
        if (session.phase() == FinalePhase.EGG_ESCAPE
                && session.eggState() == FinaleEggState.CARRIED
                && accountId.equals(session.eggCarrier())) {
            returnEgg(session, reason);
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
            if (accountId.equals(session.eggCarrier())) {
                return KitPurchaseOutcome.refused("You can't buy the kit while carrying the egg.");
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

    // --- FN-D: egg escape ---

    /**
     * A competitor explicitly interacts with the active egg. Only the first interactor this tick wins
     * (the whole method is under {@code lock}). Returns a short outcome used for player feedback.
     */
    public EggPickupOutcome pickupEgg(UUID accountId, int eggIndex) {
        synchronized (lock) {
            if (activeSession == null || activeSession.phase() != FinalePhase.EGG_ESCAPE) {
                return EggPickupOutcome.refused("The egg escape is not running.");
            }
            FinaleSession session = activeSession;
            if (session.paused()) {
                return EggPickupOutcome.refused("The finale is paused.");
            }
            if (eggIndex < 1 || eggIndex > FinaleRules.EGG_COUNT) {
                return EggPickupOutcome.refused("That egg does not exist.");
            }
            if (session.eggState() != FinaleEggState.AVAILABLE || session.eggIndex() != eggIndex) {
                return EggPickupOutcome.refused("That egg is not available.");
            }
            if (!isActiveFighter(accountId)) {
                return EggPickupOutcome.refused("Only active finale fighters can carry the egg.");
            }
            Instant now = clock.instant();
            session.setEggCarried(accountId, now.plusSeconds(eggCarrySeconds));
            persist(session);
            world.setEggGlow(accountId, true);
            world.removeEgg(eggIndex);
            String name = nameOf(accountId);
            world.broadcast("[LarpSMP] " + name + " picked up egg " + eggIndex + " of "
                    + FinaleRules.EGG_COUNT + "! Get it to the portal in " + eggCarrySeconds + "s.");
            return EggPickupOutcome.carried("You carry egg " + eggIndex + ". Reach the portal!");
        }
    }

    /**
     * The carrier enters the portal volume. Commits the delivery and spectator status first, then pays
     * the carrier's team (retried on the tick if the payout storage fails), and spawns the next egg or
     * ends the finale. A non-carrier entering the portal is ignored.
     */
    public void deliverEgg(UUID accountId) {
        synchronized (lock) {
            if (activeSession == null || activeSession.phase() != FinalePhase.EGG_ESCAPE) {
                return;
            }
            FinaleSession session = activeSession;
            if (session.paused()) {
                return; // nothing is delivered while the finale is paused
            }
            if (session.eggState() != FinaleEggState.CARRIED
                    || !accountId.equals(session.eggCarrier())) {
                return;
            }
            int eggIndex = session.eggIndex();
            // Commit the delivery: carrier becomes a finale spectator for the rest of the session.
            world.setEggGlow(accountId, false);
            world.removeEgg(eggIndex);
            world.setFinaleSpectator(accountId);
            session.putParticipant(accountId, FinaleParticipantState.SPECTATING_FINALE);
            try {
                repository.upsertParticipant(
                        session.sessionId(), accountId, FinaleParticipantState.SPECTATING_FINALE);
            } catch (SQLException exception) {
                errorLogger.accept("Failed to persist finale spectator " + accountId + ": "
                        + exception.getMessage());
            }
            awaitingRespawn.remove(accountId);
            session.setEggDelivered();
            // Keep the carrier recorded until the reward settles (needed for the team lookup on retry);
            // state NONE marks "between eggs". eggIndex stays = the delivered egg for the settlement id.
            session.loadEggState(eggIndex, FinaleEggState.NONE, accountId,
                    null, session.eggDeliveredCount(), true);
            persist(session);
            world.broadcast("[LarpSMP] " + nameOf(accountId) + " delivered egg " + eggIndex + " of "
                    + FinaleRules.EGG_COUNT + "! They now spectate the finale.");
            tryEggPayoutAndAdvance(session);
        }
    }

    /** True when this account is currently carrying the active egg (cheap gate for move events). */
    public boolean isEggCarrier(UUID accountId) {
        synchronized (lock) {
            return activeSession != null
                    && activeSession.phase() == FinalePhase.EGG_ESCAPE
                    && activeSession.eggState() == FinaleEggState.CARRIED
                    && accountId.equals(activeSession.eggCarrier());
        }
    }

    /** Server-authoritative portal overlap: delivers when the carrier is inside the portal volume. */
    public void onCarrierMove(UUID accountId, String worldName, double x, double y, double z) {
        synchronized (lock) {
            if (!isEggCarrier(accountId)) {
                return;
            }
            if (config.portal().containsLocation(worldName, x, y, z)) {
                deliverEgg(accountId);
            }
        }
    }

    /** Admin forces the active egg back to its spawn without penalty. */
    public AdminResult adminReturnEgg() {
        synchronized (lock) {
            if (activeSession == null || activeSession.phase() != FinalePhase.EGG_ESCAPE) {
                return AdminResult.error("The egg escape is not running.");
            }
            FinaleSession session = activeSession;
            if (session.eggState() != FinaleEggState.CARRIED) {
                return AdminResult.error("No egg is currently carried.");
            }
            returnEgg(session, "an admin returned it");
            return AdminResult.ok("Egg " + session.eggIndex() + " returned to its spawn.");
        }
    }

    /** Admin voids the current egg with no payout and advances to the next egg (or ends). Logged. */
    public AdminResult adminSkipEgg() {
        synchronized (lock) {
            if (activeSession == null || activeSession.phase() != FinalePhase.EGG_ESCAPE) {
                return AdminResult.error("The egg escape is not running.");
            }
            FinaleSession session = activeSession;
            int eggIndex = session.eggIndex();
            if (eggIndex < 1) {
                return AdminResult.error("No egg is active to skip.");
            }
            UUID carrier = session.eggCarrier();
            if (carrier != null) {
                world.setEggGlow(carrier, false);
            }
            world.removeEgg(eggIndex);
            errorLogger.accept("Finale admin skipped egg " + eggIndex + " (no payout)"
                    + (carrier != null ? " from carrier " + carrier : "") + ".");
            session.setEggDelivered(); // counts as consumed so the sequence still ends after five
            session.clearEgg();
            persist(session);
            world.broadcast("[LarpSMP] Egg " + eggIndex + " was voided by an admin (no reward).");
            if (session.eggDeliveredCount() >= FinaleRules.EGG_COUNT) {
                endAndRestore(session, clock.instant(), true);
            } else {
                spawnNextEgg(session, session.eggDeliveredCount() + 1);
            }
            return AdminResult.ok("Egg " + eggIndex + " skipped; advanced to the next egg.");
        }
    }

    /** Egg-stage view for the boss bar, if the egg escape is running. */
    public Optional<EggStatus> eggStatus() {
        synchronized (lock) {
            if (activeSession == null || activeSession.phase() != FinalePhase.EGG_ESCAPE) {
                return Optional.empty();
            }
            FinaleSession session = activeSession;
            boolean carried = session.eggState() == FinaleEggState.CARRIED;
            String carrierName = carried && session.eggCarrier() != null
                    ? nameOf(session.eggCarrier()) : null;
            long secondsLeft = 0L;
            float fraction = 0.0f;
            if (carried && session.eggCarryDeadline() != null) {
                long millis = session.eggCarryDeadline().toEpochMilli() - clock.instant().toEpochMilli();
                secondsLeft = Math.max(0L, millis / 1000L);
                fraction = Math.max(0.0f, Math.min(1.0f, (float) secondsLeft / Math.max(1, eggCarrySeconds)));
            }
            return Optional.of(new EggStatus(
                    session.eggIndex(), session.eggDeliveredCount(), carried, carrierName,
                    secondsLeft, fraction));
        }
    }

    private void eggTickOnce(FinaleSession session) {
        if (session.eggRewardPending()) {
            tryEggPayoutAndAdvance(session);
            return;
        }
        if (session.eggState() == FinaleEggState.CARRIED
                && session.eggCarryDeadline() != null
                && !clock.instant().isBefore(session.eggCarryDeadline())) {
            returnEgg(session, "the carry timer expired");
            return;
        }
        if (session.eggState() == FinaleEggState.NONE
                && session.eggDeliveredCount() < FinaleRules.EGG_COUNT) {
            // Defensive: no egg active and the run is unfinished (e.g. after an odd restart) → re-spawn.
            spawnNextEgg(session, session.eggDeliveredCount() + 1);
        }
    }

    private void returnEgg(FinaleSession session, String reason) {
        int eggIndex = session.eggIndex();
        UUID carrier = session.eggCarrier();
        if (carrier != null) {
            world.setEggGlow(carrier, false);
        }
        session.setEggAvailable(eggIndex);
        persist(session);
        world.spawnEgg(eggIndex, eggSpawn(eggIndex));
        world.broadcast("[LarpSMP] Egg " + eggIndex + " returned to its spawn (" + reason + ").");
    }

    private void spawnNextEgg(FinaleSession session, int eggIndex) {
        session.setEggAvailable(eggIndex);
        persist(session);
        world.spawnEgg(eggIndex, eggSpawn(eggIndex));
        world.broadcast("[LarpSMP] Egg " + eggIndex + " of " + FinaleRules.EGG_COUNT
                + " has appeared! Claim it and reach the portal.");
    }

    private void tryEggPayoutAndAdvance(FinaleSession session) {
        int deliveredIndex = session.eggDeliveredCount();
        UUID carrier = session.eggCarrier();
        UUID teamId = carrier == null
                ? null
                : teams.teamOf(carrier).map(Team::id).orElse(null);
        if (teamId != null) {
            String externalId = "finale:" + session.sessionId() + ":egg:" + deliveredIndex;
            boolean paid = eggReward.pay(externalId, teamId, eggTeamReward);
            if (!paid) {
                // Delivery stays committed; retry the same settlement id on the next tick.
                persist(session);
                return;
            }
            if (eggTeamReward > 0) {
                world.broadcast("[LarpSMP] Egg " + deliveredIndex + " reward: $" + eggTeamReward
                        + " to the carrier's team.");
            }
        } else {
            errorLogger.accept("Finale egg " + deliveredIndex
                    + " delivered by a carrier with no team; no reward paid.");
        }
        // Settled (or unrewardable): finish this egg and advance.
        session.setEggRewardPending(false);
        session.clearEgg();
        if (deliveredIndex >= FinaleRules.EGG_COUNT) {
            endAndRestore(session, clock.instant(), true);
        } else {
            spawnNextEgg(session, deliveredIndex + 1);
        }
    }

    /** On restart: a carried egg returns to its spawn (no ghost carrier); a missing egg respawns. */
    private void restoreEggEscape(FinaleSession session) {
        if (session.eggRewardPending()) {
            // A delivery committed before the crash; the next tick retries its payout.
            return;
        }
        if (session.eggState() == FinaleEggState.CARRIED) {
            UUID carrier = session.eggCarrier();
            if (carrier != null) {
                world.setEggGlow(carrier, false);
            }
            int eggIndex = session.eggIndex();
            session.setEggAvailable(eggIndex);
            persist(session);
            world.spawnEgg(eggIndex, eggSpawn(eggIndex));
            world.broadcast("[LarpSMP] Egg " + eggIndex + " returned to its spawn after a restart.");
        } else if (session.eggState() == FinaleEggState.AVAILABLE) {
            world.spawnEgg(session.eggIndex(), eggSpawn(session.eggIndex()));
        } else if (session.eggDeliveredCount() < FinaleRules.EGG_COUNT) {
            spawnNextEgg(session, session.eggDeliveredCount() + 1);
        }
    }

    private FinaleSpawnPoint eggSpawn(int eggIndex) {
        List<FinaleSpawnPoint> spawns = config.eggSpawns();
        int zeroBased = eggIndex - 1;
        if (zeroBased < 0 || zeroBased >= spawns.size()) {
            return FinaleSpawnPoint.undefined();
        }
        return spawns.get(zeroBased);
    }

    private String nameOf(UUID accountId) {
        String name = world.username(accountId);
        return name != null ? name : accountId.toString();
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
            // EGG_ESCAPE (FN-D) — no capture point; the five-egg run begins.
            session.setStage(0);
            session.clearCapture();
            session.clearEgg();
            persist(session);
            world.broadcast(config.messages().stageBegan());
            spawnNextEgg(session, 1);
        }
    }

    private boolean endAndRestore(FinaleSession session, Instant now, boolean broadcast) {
        // Clear any live egg artifact/glow before bodies are restored.
        if (session.eggCarrier() != null) {
            world.setEggGlow(session.eggCarrier(), false);
        }
        if (session.eggIndex() > 0) {
            world.removeEgg(session.eggIndex());
        }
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

    public record EggStatus(
            int eggIndex, int deliveredCount, boolean carried,
            @Nullable String carrierName, long secondsLeft, float timerFraction) {
    }

    public record KitPurchaseOutcome(boolean success, String message) {
        public static KitPurchaseOutcome purchased(String message) {
            return new KitPurchaseOutcome(true, message);
        }

        public static KitPurchaseOutcome refused(String message) {
            return new KitPurchaseOutcome(false, message);
        }
    }

    public record EggPickupOutcome(boolean success, String message) {
        public static EggPickupOutcome carried(String message) {
            return new EggPickupOutcome(true, message);
        }

        public static EggPickupOutcome refused(String message) {
            return new EggPickupOutcome(false, message);
        }
    }
}
