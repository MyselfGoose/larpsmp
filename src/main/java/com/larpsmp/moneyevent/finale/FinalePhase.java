package com.larpsmp.moneyevent.finale;

/**
 * Lifecycle of the Day 5 finale.
 *
 * <p>Progression is linear: {@code STAGE_ONE → INTERMISSION_ONE → STAGE_TWO →
 * INTERMISSION_TWO → EGG_ESCAPE → ENDED}. Stage objective logic arrives in FN-C and the egg
 * escape in FN-D; FN-A owns the skeleton, the intermission timers, and the phase transitions.
 */
public enum FinalePhase {
    IDLE,
    STAGE_ONE,
    INTERMISSION_ONE,
    STAGE_TWO,
    INTERMISSION_TWO,
    EGG_ESCAPE,
    ENDED;

    /** True while the finale is running (a snapshot freeze and mutex are in force). */
    public boolean isLive() {
        return this != IDLE && this != ENDED;
    }

    public boolean isIntermission() {
        return this == INTERMISSION_ONE || this == INTERMISSION_TWO;
    }

    public boolean isCaptureStage() {
        return this == STAGE_ONE || this == STAGE_TWO;
    }

    /** The capture stage number (1 or 2) for a stage phase; 0 otherwise. */
    public int stageNumber() {
        return switch (this) {
            case STAGE_ONE -> 1;
            case STAGE_TWO -> 2;
            default -> 0;
        };
    }

    /** The phase that follows this one in the finale sequence. {@code ENDED} is terminal. */
    public FinalePhase next() {
        return switch (this) {
            case IDLE -> STAGE_ONE;
            case STAGE_ONE -> INTERMISSION_ONE;
            case INTERMISSION_ONE -> STAGE_TWO;
            case STAGE_TWO -> INTERMISSION_TWO;
            case INTERMISSION_TWO -> EGG_ESCAPE;
            case EGG_ESCAPE, ENDED -> ENDED;
        };
    }
}
