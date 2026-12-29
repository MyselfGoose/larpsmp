package com.larpsmp.moneyevent.finale;

import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Bukkit-side side effects invoked by {@link FinaleService}. Tests may no-op or fake these.
 */
public interface FinaleWorldActions {

    FinaleWorldActions NOOP = new FinaleWorldActions() {
    };

    default void teleport(UUID accountId, FinaleSpawnPoint spawn) {
    }

    default void clearInventory(UUID accountId) {
    }

    default void setSurvival(UUID accountId) {
    }

    default void healFully(UUID accountId) {
    }

    /** Clears finale-owned visual state (glow, spectator/adventure gamemode) on restore. */
    default void clearFinaleEffects(UUID accountId) {
    }

    default Optional<FinaleBodySnapshot> captureBody(UUID accountId) {
        return Optional.empty();
    }

    /** Captures the admin's current inventory as the saved finale kit, or empty if offline. */
    default Optional<FinaleKit> captureKit(UUID accountId) {
        return Optional.empty();
    }

    /** Replaces the player's inventory/armor/offhand with the saved kit (main thread). */
    default void applyKit(UUID accountId, FinaleKit kit) {
    }

    /**
     * Restores a participant's pre-finale body.
     *
     * @return {@code true} when the body was applied to an online player, or the player is offline
     *     (their persisted survival body is already intact); {@code false} only when an online
     *     restore failed and the account should be shown as unrestored.
     */
    default boolean restoreBody(FinaleBodySnapshot snapshot) {
        return true;
    }

    default boolean isOnline(UUID accountId) {
        return false;
    }

    /** True when a Bukkit world with this name is loaded; start refuses otherwise. */
    default boolean isWorldLoaded(@Nullable String worldName) {
        return worldName != null;
    }

    default void broadcast(String message) {
    }

    default void send(UUID accountId, String message) {
    }

    default @Nullable String username(UUID accountId) {
        return null;
    }
}
