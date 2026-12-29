package com.larpsmp.moneyevent.finale;

/**
 * Per-account role within a finale session.
 *
 * <p>{@code ACTIVE} competitors fight and chase objectives; {@code SPECTATING_FINALE} is used by
 * FN-D once an egg carrier has delivered. FN-A only ever sets {@code ACTIVE}.
 */
public enum FinaleParticipantState {
    ACTIVE,
    SPECTATING_FINALE
}
