package com.larpsmp.moneyevent.finale;

/**
 * Fixed finale constants shared across the finale subsystem.
 */
public final class FinaleRules {

    /** Kill-money / settlement event id for finale participants (used from FN-B onward). */
    public static final String EVENT_ID = "finale";

    /** Default intermission length, overridable via {@code finale.intermission-seconds}. */
    public static final int DEFAULT_INTERMISSION_SECONDS = 180;

    /** Number of admin-ordered capture points on the finale map (FN-C). */
    public static final int CAPTURE_POINT_COUNT = 3;

    /** Number of ordered escape eggs (FN-D). */
    public static final int EGG_COUNT = 5;

    private FinaleRules() {
    }
}
