package com.larpsmp.moneyevent.policy;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.Nullable;

/**
 * Current policy values, cached. {@link #refresh()} (blocking JDBC) is called on a timer off the main
 * thread and after every change, so a change applies everywhere within seconds and without a restart.
 * Reads never block and never fail: an invalid, missing or unreadable value is the catalog default.
 */
public final class PolicyService {

    private final PolicyRepository repository;
    private final Logger logger;
    private volatile Map<String, String> values = Map.of();

    public PolicyService(PolicyRepository repository, Logger logger) {
        this.repository = repository;
        this.logger = logger;
    }

    /** A service that only ever returns defaults (tests and a missing database). */
    public static PolicyService defaults() {
        return new PolicyService(null, Logger.getLogger("PolicyService"));
    }

    /** A service over fixed values (tests). Invalid entries fall back to defaults exactly as a refresh would. */
    public static PolicyService withValues(Map<String, String> raw) {
        PolicyService service = defaults();
        Map<String, String> loaded = new HashMap<>();
        raw.forEach((key, value) -> PolicyCatalog.find(key).flatMap(setting -> setting.normalise(value))
                .ifPresent(valid -> loaded.put(key, valid)));
        service.values = Map.copyOf(loaded);
        return service;
    }

    public void refresh() {
        if (repository == null) {
            return;
        }
        try {
            Map<String, String> loaded = new HashMap<>();
            for (Map.Entry<String, String> entry : repository.loadAll().entrySet()) {
                PolicyCatalog.find(entry.getKey()).flatMap(setting -> setting.normalise(entry.getValue()))
                        .ifPresent(value -> loaded.put(entry.getKey(), value));
            }
            values = Map.copyOf(loaded);
        } catch (SQLException exception) {
            logger.log(Level.WARNING, "Could not refresh platform policy; keeping the last known values", exception);
        }
    }

    /** The value that removes a stored override, restoring the catalogue default. */
    public static final String RESET_VALUE = "default";

    /** Validates, stores and applies one setting ({@link #RESET_VALUE} restores the default). Empty means the key or value is not acceptable. */
    public Optional<String> set(String key, String rawValue, @Nullable UUID updatedBy) throws SQLException {
        Optional<PolicyCatalog.Setting> setting = PolicyCatalog.find(key);
        if (setting.isEmpty()) {
            return Optional.empty();
        }
        if (RESET_VALUE.equalsIgnoreCase(rawValue == null ? "" : rawValue.trim())) {
            repository.delete(key);
            refresh();
            return Optional.of(setting.get().defaultValue());
        }
        Optional<String> value = setting.get().normalise(rawValue);
        if (value.isEmpty()) {
            return Optional.empty();
        }
        repository.upsert(key, value.get(), updatedBy);
        refresh();
        return value;
    }

    public String text(String key) {
        String stored = values.get(key);
        if (stored != null) {
            return stored;
        }
        return PolicyCatalog.find(key).map(PolicyCatalog.Setting::defaultValue)
                .orElseThrow(() -> new IllegalArgumentException("Unknown policy key " + key));
    }

    public long number(String key) {
        return Long.parseLong(text(key));
    }

    public boolean flag(String key) {
        return Boolean.parseBoolean(text(key));
    }

    public Action action(String key) {
        return switch (text(key)) {
            case "allow" -> Action.ALLOW;
            case "step_up" -> Action.STEP_UP;
            default -> Action.DENY;
        };
    }

    public enum Action { DENY, STEP_UP, ALLOW }
}
