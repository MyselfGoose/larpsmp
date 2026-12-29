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

    /** Default price of the per-life finale kit, overridable via {@code finale.kit-price} (FN-B). */
    public static final int DEFAULT_KIT_PRICE = 10;

    /** Default finale respawn protection window, {@code finale.spawn-protection-seconds} (FN-B). */
    public static final int DEFAULT_SPAWN_PROTECTION_SECONDS = 10;

    /** Kit id under which the single finale kit is stored. */
    public static final String KIT_ID = "finale";

    private FinaleRules() {
    }
}
