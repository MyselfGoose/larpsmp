package com.larpsmp.moneyevent.auth;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RememberAdmissionRuleTest {
    private static final Instant NOW = Instant.parse("2027-01-01T12:00:00Z");

    private static RememberSession session(Instant lastUsed, Instant revokedAt) {
        return new RememberSession(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                lastUsed.minus(Duration.ofDays(1)), lastUsed, revokedAt, null);
    }

    @Test
    void anOrdinaryRecentSessionIsAdmitted() {
        assertTrue(AuthConnectionListener.rememberAllowed(session(NOW.minus(Duration.ofDays(2)), null), false, NOW, 14));
    }

    @Test
    void adminsAndOperatorsAreNeverAutoAdmitted() {
        assertFalse(AuthConnectionListener.rememberAllowed(session(NOW.minus(Duration.ofHours(1)), null), true, NOW, 14));
    }

    @Test
    void anOldOrRevokedSessionIsNotAdmitted() {
        assertFalse(AuthConnectionListener.rememberAllowed(session(NOW.minus(Duration.ofDays(15)), null), false, NOW, 14));
        assertFalse(AuthConnectionListener.rememberAllowed(session(NOW.minus(Duration.ofDays(1)), NOW), false, NOW, 14));
    }

    @Test
    void theDefaultKeepsRememberMeOff() throws Exception {
        var yaml = new org.bukkit.configuration.file.YamlConfiguration();
        try (var in = getClass().getResourceAsStream("/config.yml")) {
            yaml.loadFromString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
        }
        assertFalse(yaml.getBoolean("auth.auto-login-bound-uuid", true));
    }
}
