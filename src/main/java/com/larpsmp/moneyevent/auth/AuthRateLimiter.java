package com.larpsmp.moneyevent.auth;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Simple in-memory rate limiter for failed auth attempts keyed by Minecraft profile UUID.
 */
public final class AuthRateLimiter {

    private final int maxAttempts;
    private final long windowMillis;
    private final Map<UUID, FailureWindow> failures = new ConcurrentHashMap<>();
    private final Map<String, FailureWindow> keyed = new ConcurrentHashMap<>();
    private final int maxAccountFailures;
    private final long accountWindowSeconds;
    private final int maxAddressFailures;
    private final long addressWindowMillis;
    private volatile @org.jetbrains.annotations.Nullable AccountLoginFailureRepository accountFailures;

    public AuthRateLimiter(AuthConfig.RateLimitConfig config) {
        this.maxAttempts = Math.max(1, config.maxAttempts());
        this.windowMillis = Math.max(1L, config.windowSeconds()) * 1_000L;
        this.maxAccountFailures = Math.max(1, config.maxAccountFailures());
        this.accountWindowSeconds = Math.max(1L, config.accountWindowSeconds());
        this.maxAddressFailures = Math.max(1, config.maxAddressFailures());
        this.addressWindowMillis = Math.max(1L, config.addressWindowSeconds()) * 1_000L;
    }

    /** Enables the persistent per-account counter (without it only the in-memory limits apply). */
    public void setAccountFailureStore(@org.jetbrains.annotations.Nullable AccountLoginFailureRepository store) {
        this.accountFailures = store;
    }

    // --- per target account (database) ---

    /** True when this account has had too many failed guesses lately, whoever made them. Fails closed. */
    public boolean isAccountLimited(UUID accountId) {
        AccountLoginFailureRepository store = accountFailures;
        if (store == null) {
            return false;
        }
        try {
            return store.countSince(accountId, accountWindowSeconds) >= maxAccountFailures;
        } catch (java.sql.SQLException exception) {
            return true;
        }
    }

    public void recordAccountFailure(UUID accountId) {
        AccountLoginFailureRepository store = accountFailures;
        if (store != null) {
            try {
                store.record(accountId);
            } catch (java.sql.SQLException ignored) {
                // The in-memory limits still apply; the login itself will surface a real database outage.
            }
        }
    }

    public void clearAccount(UUID accountId) {
        AccountLoginFailureRepository store = accountFailures;
        if (store != null) {
            try {
                store.clear(accountId);
            } catch (java.sql.SQLException ignored) {
                // Stale counts simply age out of the window.
            }
        }
    }

    // --- per client address and per typed identifier (memory) ---

    public boolean isAddressLimited(@org.jetbrains.annotations.Nullable String address) {
        return address != null && isKeyLimited("ip:" + address, maxAddressFailures, addressWindowMillis);
    }

    public void recordAddressFailure(@org.jetbrains.annotations.Nullable String address) {
        if (address != null) {
            recordKey("ip:" + address, addressWindowMillis);
        }
    }

    /** What was typed in the identifier box, whether or not it names an account: no guess is free. */
    public boolean isIdentifierLimited(String identifier) {
        return isKeyLimited("id:" + identifier.toLowerCase(java.util.Locale.ROOT), maxAccountFailures,
                accountWindowSeconds * 1_000L);
    }

    public void recordIdentifierFailure(String identifier) {
        recordKey("id:" + identifier.toLowerCase(java.util.Locale.ROOT), accountWindowSeconds * 1_000L);
    }

    public void clearIdentifier(String identifier) {
        keyed.remove("id:" + identifier.toLowerCase(java.util.Locale.ROOT));
    }

    // --- signups per client address (memory; the unverified-account cap is the database-backed backstop) ---

    private static final long SIGNUP_WINDOW_MILLIS = 24L * 3_600_000L;

    public boolean isSignupAddressLimited(@org.jetbrains.annotations.Nullable String address, int max) {
        return address != null && isKeyLimited("su:" + address, Math.max(1, max), SIGNUP_WINDOW_MILLIS);
    }

    public void recordSignup(@org.jetbrains.annotations.Nullable String address) {
        if (address != null) {
            recordKey("su:" + address, SIGNUP_WINDOW_MILLIS);
        }
    }

    private boolean isKeyLimited(String key, int max, long window) {
        FailureWindow existing = keyed.get(key);
        if (existing == null) {
            return false;
        }
        if (System.currentTimeMillis() - existing.startedAtMillis() >= window) {
            keyed.remove(key, existing);
            return false;
        }
        return existing.attempts().get() >= max;
    }

    private void recordKey(String key, long window) {
        long now = System.currentTimeMillis();
        keyed.compute(key, (ignored, existing) -> {
            if (existing == null || now - existing.startedAtMillis() >= window) {
                return new FailureWindow(now, new AtomicInteger(1));
            }
            existing.attempts().incrementAndGet();
            return existing;
        });
    }

    public boolean isLimited(UUID profileId) {
        FailureWindow window = failures.get(profileId);
        if (window == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (now - window.startedAtMillis() >= windowMillis) {
            failures.remove(profileId, window);
            return false;
        }
        return window.attempts().get() >= maxAttempts;
    }

    public void recordFailure(UUID profileId) {
        long now = System.currentTimeMillis();
        failures.compute(profileId, (ignored, existing) -> {
            if (existing == null || now - existing.startedAtMillis() >= windowMillis) {
                return new FailureWindow(now, new AtomicInteger(1));
            }
            existing.attempts().incrementAndGet();
            return existing;
        });
    }

    public void clear(UUID profileId) {
        failures.remove(profileId);
    }

    /**
     * Removes expired windows. Safe to call periodically.
     */
    public void purgeExpired() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, FailureWindow>> iterator = failures.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, FailureWindow> entry = iterator.next();
            if (now - entry.getValue().startedAtMillis() >= windowMillis) {
                iterator.remove();
            }
        }
        long longest = Math.max(SIGNUP_WINDOW_MILLIS, Math.max(addressWindowMillis, accountWindowSeconds * 1_000L));
        keyed.entrySet().removeIf(entry -> now - entry.getValue().startedAtMillis() >= longest);
    }

    private record FailureWindow(long startedAtMillis, AtomicInteger attempts) {
    }
}
