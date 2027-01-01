package com.larpsmp.moneyevent.policy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jetbrains.annotations.Nullable;

/**
 * Every operator-editable platform setting, with its type, bounds and default. The plugin is the
 * authority: a stored value that is missing or no longer valid falls back to the default, so a bad
 * row can never widen what an admin may do. The website shows the same list (web-policy.json).
 */
public final class PolicyCatalog {

    public enum Type { CHOICE, INT, BOOL }

    /** A setting. For CHOICE the allowed values are {@code choices}; for INT the range is min..max. */
    public record Setting(String key, String group, String label, String help, Type type, String defaultValue,
                          List<String> choices, long min, long max) {

        /** Validates and normalises a candidate value; empty means it is not acceptable. */
        public Optional<String> normalise(@Nullable String raw) {
            if (raw == null) {
                return Optional.empty();
            }
            String value = raw.trim().toLowerCase(java.util.Locale.ROOT);
            switch (type) {
                case CHOICE -> {
                    return choices.contains(value) ? Optional.of(value) : Optional.empty();
                }
                case BOOL -> {
                    return value.equals("true") || value.equals("false") ? Optional.of(value) : Optional.empty();
                }
                case INT -> {
                    if (!value.matches("^[0-9]{1,9}$")) {
                        return Optional.empty();
                    }
                    long number = Long.parseLong(value);
                    return number >= min && number <= max ? Optional.of(Long.toString(number)) : Optional.empty();
                }
                default -> {
                    return Optional.empty();
                }
            }
        }
    }

    public static final String SELF_MONEY = "admin.self.money";
    public static final String SELF_STANDING = "admin.self.standing";
    public static final String TEAM_MONEY = "admin.team.money";
    public static final String TEAM_STANDING = "admin.team.standing";
    public static final String MONEY_STEP_UP_OVER = "admin.money.step_up_over";
    public static final String MONEY_WINDOW_MINUTES = "admin.money.window_minutes";
    public static final String MONEY_WINDOW_STEP_UP_OVER = "admin.money.window_step_up_over";
    public static final String MONEY_WINDOW_CAP = "admin.money.window_cap";
    public static final String COMMANDS_PER_10_MIN = "admin.commands_per_10_min";
    public static final String LINK_TOTALS_AND_PLAYERS = "public.link_totals_and_players";

    private static final List<String> ACTION = List.of("deny", "step_up", "allow");

    private static final List<Setting> SETTINGS = List.of(
            new Setting(SELF_MONEY, "Competing admins", "Money aimed at yourself",
                    "When an admin who is also a competitor gives, takes or sets money on their own account. Deny blocks it, step up asks for a fresh email code.",
                    Type.CHOICE, "deny", ACTION, 0, 0),
            new Setting(TEAM_MONEY, "Competing admins", "Money aimed at your own team",
                    "Money changes on a teammate of the acting admin, which moves their team's total.",
                    Type.CHOICE, "step_up", ACTION, 0, 0),
            new Setting(SELF_STANDING, "Competing admins", "Role, tier, team or visibility aimed at yourself",
                    "Changing your own role, tier, team or balance visibility.",
                    Type.CHOICE, "step_up", ACTION, 0, 0),
            new Setting(TEAM_STANDING, "Competing admins", "Role, tier, team or visibility on your own team",
                    "The same changes on a teammate, or moving someone onto the acting admin's team.",
                    Type.CHOICE, "step_up", ACTION, 0, 0),
            new Setting(MONEY_STEP_UP_OVER, "Money safeguards", "Fresh code above (per command, $)",
                    "A single give or take above this amount needs a fresh email code. 0 means always.",
                    Type.INT, "100", List.of(), 0, 1_000_000),
            new Setting(MONEY_WINDOW_MINUTES, "Money safeguards", "Rolling window (minutes)",
                    "Window for the running total below.",
                    Type.INT, "10", List.of(), 1, 1440),
            new Setting(MONEY_WINDOW_STEP_UP_OVER, "Money safeguards", "Fresh code above (running total, $)",
                    "Once one admin has moved more than this in the window, further changes need a fresh code. Stops splitting a big change into small ones.",
                    Type.INT, "100", List.of(), 0, 10_000_000),
            new Setting(MONEY_WINDOW_CAP, "Money safeguards", "Hard cap per window ($, 0 = none)",
                    "Refuses any change that would push one admin's running total over this, even with a fresh code.",
                    Type.INT, "0", List.of(), 0, 100_000_000),
            new Setting(COMMANDS_PER_10_MIN, "Money safeguards", "Commands per admin per 10 minutes",
                    "Throttle on website commands from one account.",
                    Type.INT, "60", List.of(), 5, 1000),
            new Setting(LINK_TOTALS_AND_PLAYERS, "Public visibility", "Hiding team totals also hides player balances",
                    "On: while team totals are hidden, player balances and money amounts in the public feed are hidden too, because visitors could add them up. Off: the two switches are independent.",
                    Type.BOOL, "true", List.of(), 0, 1));

    private static final Map<String, Setting> BY_KEY;

    static {
        Map<String, Setting> map = new LinkedHashMap<>();
        for (Setting setting : SETTINGS) {
            map.put(setting.key(), setting);
        }
        BY_KEY = Map.copyOf(map);
    }

    private PolicyCatalog() {
    }

    public static List<Setting> all() {
        return SETTINGS;
    }

    public static Optional<Setting> find(String key) {
        return Optional.ofNullable(BY_KEY.get(key));
    }
}
