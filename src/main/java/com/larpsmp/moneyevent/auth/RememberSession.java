package com.larpsmp.moneyevent.auth;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * A durable remember-me session binding a LarpSMP account to a connecting Minecraft UUID.
 *
 * <p>The Minecraft UUID is the sole presenter of trust. No passwords, hashes, or emails
 * are stored here (see {@code V018__auth_remember_sessions.sql}).
 */
public record RememberSession(
        UUID id,
        UUID accountId,
        UUID minecraftUuid,
        Instant createdAt,
        Instant lastUsedAt,
        @Nullable Instant revokedAt,
        @Nullable String revokeReason
) {

    public boolean isActive() {
        return revokedAt == null;
    }
}
