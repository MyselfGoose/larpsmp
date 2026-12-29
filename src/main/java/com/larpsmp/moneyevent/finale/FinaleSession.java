package com.larpsmp.moneyevent.finale;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Mutable in-memory finale session. Persistence is handled by {@link FinaleService} via
 * {@link JdbcFinaleRepository}.
 */
public final class FinaleSession {

    private final UUID sessionId;
    private FinalePhase phase;
    private int stage;
    private boolean paused;
    private @Nullable Instant intermissionDeadline;
    private @Nullable Long intermissionRemainingMillis;
    private final Instant createdAt;
    private Instant updatedAt;
    private @Nullable Instant endedAt;

    // FN-C capture stage state (one point active at a time; -1 = none open).
    private int capturePointIndex = -1;
    private @Nullable UUID captureOwner;
    private long captureProgressMillis;
    private String captureThresholds = "";
    private boolean capturePending;

    // FN-D egg escape state (one active egg at a time; index 1-5, 0 = none).
    private int eggIndex;
    private FinaleEggState eggState = FinaleEggState.NONE;
    private @Nullable UUID eggCarrier;
    private @Nullable Instant eggCarryDeadline;
    private int eggDeliveredCount;
    private boolean eggRewardPending;

    private final Map<UUID, FinaleBodySnapshot> bodySnapshots = new LinkedHashMap<>();
    private final Map<UUID, FinaleParticipantState> participants = new LinkedHashMap<>();
    /** Current life id per participant; a new id each respawn gates the once-per-life kit (FN-B). */
    private final Map<UUID, UUID> currentLives = new LinkedHashMap<>();
    /** Accounts whose live body could not be restored on end; in-memory, for {@code status}. */
    private final Set<UUID> restoreFailures = new LinkedHashSet<>();

    public FinaleSession(
            UUID sessionId,
            FinalePhase phase,
            int stage,
            boolean paused,
            @Nullable Instant intermissionDeadline,
            @Nullable Long intermissionRemainingMillis,
            Instant createdAt,
            Instant updatedAt,
            @Nullable Instant endedAt
    ) {
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
        this.phase = Objects.requireNonNull(phase, "phase");
        this.stage = Math.max(1, stage);
        this.paused = paused;
        this.intermissionDeadline = intermissionDeadline;
        this.intermissionRemainingMillis = intermissionRemainingMillis;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
        this.endedAt = endedAt;
    }

    public static FinaleSession create(UUID sessionId, Instant now) {
        return new FinaleSession(sessionId, FinalePhase.STAGE_ONE, 1, false, null, null, now, now, null);
    }

    public UUID sessionId() {
        return sessionId;
    }

    public FinalePhase phase() {
        return phase;
    }

    public int stage() {
        return stage;
    }

    public boolean paused() {
        return paused;
    }

    public @Nullable Instant intermissionDeadline() {
        return intermissionDeadline;
    }

    public @Nullable Long intermissionRemainingMillis() {
        return intermissionRemainingMillis;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public @Nullable Instant endedAt() {
        return endedAt;
    }

    public Map<UUID, FinaleBodySnapshot> bodySnapshots() {
        return Map.copyOf(bodySnapshots);
    }

    public Optional<FinaleBodySnapshot> bodySnapshot(UUID accountId) {
        return Optional.ofNullable(bodySnapshots.get(accountId));
    }

    public boolean hasSnapshot(UUID accountId) {
        return bodySnapshots.containsKey(accountId);
    }

    public Map<UUID, FinaleParticipantState> participants() {
        return Map.copyOf(participants);
    }

    public boolean isParticipant(UUID accountId) {
        return participants.containsKey(accountId);
    }

    public FinaleParticipantState participantState(UUID accountId) {
        return participants.getOrDefault(accountId, FinaleParticipantState.ACTIVE);
    }

    public int capturePointIndex() {
        return capturePointIndex;
    }

    public @Nullable UUID captureOwner() {
        return captureOwner;
    }

    public long captureProgressMillis() {
        return captureProgressMillis;
    }

    public String captureThresholds() {
        return captureThresholds;
    }

    public boolean capturePending() {
        return capturePending;
    }

    public int eggIndex() {
        return eggIndex;
    }

    public FinaleEggState eggState() {
        return eggState;
    }

    public @Nullable UUID eggCarrier() {
        return eggCarrier;
    }

    public @Nullable Instant eggCarryDeadline() {
        return eggCarryDeadline;
    }

    public int eggDeliveredCount() {
        return eggDeliveredCount;
    }

    public boolean eggRewardPending() {
        return eggRewardPending;
    }

    public Optional<UUID> currentLife(UUID accountId) {
        return Optional.ofNullable(currentLives.get(accountId));
    }

    public Map<UUID, UUID> currentLives() {
        return Map.copyOf(currentLives);
    }

    public Set<UUID> restoreFailures() {
        return Set.copyOf(restoreFailures);
    }

    public int participantCount() {
        return participants.size();
    }

    // --- mutations (package-private; the service owns persistence) ---

    void touch(Instant now) {
        this.updatedAt = now;
    }

    void setPhase(FinalePhase phase, Instant now) {
        this.phase = Objects.requireNonNull(phase, "phase");
        touch(now);
    }

    void setStage(int stage) {
        this.stage = Math.max(1, stage);
    }

    void setPaused(boolean paused) {
        this.paused = paused;
    }

    void setIntermissionDeadline(@Nullable Instant deadline) {
        this.intermissionDeadline = deadline;
    }

    void setIntermissionRemainingMillis(@Nullable Long remaining) {
        this.intermissionRemainingMillis = remaining;
    }

    void putBodySnapshot(FinaleBodySnapshot snapshot) {
        bodySnapshots.put(snapshot.accountId(), snapshot);
    }

    void putParticipant(UUID accountId, FinaleParticipantState state) {
        participants.put(accountId, Objects.requireNonNull(state, "state"));
    }

    void setCurrentLife(UUID accountId, UUID lifeId) {
        currentLives.put(accountId, Objects.requireNonNull(lifeId, "lifeId"));
    }

    void openCapturePoint(int index) {
        this.capturePointIndex = index;
        this.captureOwner = null;
        this.captureProgressMillis = 0;
        this.captureThresholds = "";
        this.capturePending = false;
    }

    void setCaptureProgress(@Nullable UUID owner, long progressMillis, String thresholdsCsv) {
        this.captureOwner = owner;
        this.captureProgressMillis = Math.max(0, progressMillis);
        this.captureThresholds = thresholdsCsv == null ? "" : thresholdsCsv;
    }

    void setCapturePending(boolean pending) {
        this.capturePending = pending;
    }

    void clearCapture() {
        openCapturePoint(-1);
    }

    void setEggAvailable(int index) {
        this.eggIndex = index;
        this.eggState = FinaleEggState.AVAILABLE;
        this.eggCarrier = null;
        this.eggCarryDeadline = null;
        this.eggRewardPending = false;
    }

    void setEggCarried(UUID carrier, Instant deadline) {
        this.eggState = FinaleEggState.CARRIED;
        this.eggCarrier = Objects.requireNonNull(carrier, "carrier");
        this.eggCarryDeadline = deadline;
    }

    void setEggDelivered() {
        this.eggDeliveredCount = Math.min(FinaleRules.EGG_COUNT, this.eggDeliveredCount + 1);
    }

    void setEggRewardPending(boolean pending) {
        this.eggRewardPending = pending;
    }

    void clearEgg() {
        this.eggIndex = 0;
        this.eggState = FinaleEggState.NONE;
        this.eggCarrier = null;
        this.eggCarryDeadline = null;
        this.eggRewardPending = false;
    }

    void loadEggState(
            int index, FinaleEggState state, @Nullable UUID carrier,
            @Nullable Instant deadline, int deliveredCount, boolean rewardPending) {
        this.eggIndex = index;
        this.eggState = Objects.requireNonNull(state, "state");
        this.eggCarrier = carrier;
        this.eggCarryDeadline = deadline;
        this.eggDeliveredCount = Math.max(0, deliveredCount);
        this.eggRewardPending = rewardPending;
    }

    void loadCaptureState(
            int index, @Nullable UUID owner, long progressMillis, String thresholdsCsv, boolean pending) {
        this.capturePointIndex = index;
        this.captureOwner = owner;
        this.captureProgressMillis = Math.max(0, progressMillis);
        this.captureThresholds = thresholdsCsv == null ? "" : thresholdsCsv;
        this.capturePending = pending;
    }

    void recordRestoreFailure(UUID accountId) {
        restoreFailures.add(accountId);
    }

    void clearRestoreFailure(UUID accountId) {
        restoreFailures.remove(accountId);
    }

    void end(Instant now) {
        this.phase = FinalePhase.ENDED;
        this.endedAt = now;
        this.paused = false;
        this.intermissionDeadline = null;
        this.intermissionRemainingMillis = null;
        touch(now);
    }

    void loadBodySnapshots(Map<UUID, FinaleBodySnapshot> values) {
        bodySnapshots.clear();
        bodySnapshots.putAll(values);
    }

    void loadParticipants(Map<UUID, FinaleParticipantState> values) {
        participants.clear();
        participants.putAll(values);
    }

    void loadCurrentLives(Map<UUID, UUID> values) {
        currentLives.clear();
        currentLives.putAll(values);
    }
}
