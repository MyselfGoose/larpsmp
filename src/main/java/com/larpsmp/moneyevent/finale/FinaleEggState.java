package com.larpsmp.moneyevent.finale;

/**
 * State of the single active escape egg during {@link FinalePhase#EGG_ESCAPE}.
 *
 * <p>Delivery and void are momentary (the session immediately advances to the next egg or ends), so
 * only {@code NONE}, {@code AVAILABLE} and {@code CARRIED} are persisted.
 */
public enum FinaleEggState {
    /** Not in the egg stage, or between eggs. */
    NONE,
    /** Current egg is sitting at its spawn, waiting to be picked up. */
    AVAILABLE,
    /** Current egg is bound to a carrier and on the clock. */
    CARRIED
}
