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

    private static final List<Setting> SETTINGS = load();

    private static final Map<String, Setting> BY_KEY;

    static {
        Map<String, Setting> map = new LinkedHashMap<>();
        for (Setting setting : SETTINGS) {
            map.put(setting.key(), setting);
        }
        BY_KEY = Map.copyOf(map);
    }

    /** The setting list is policy-settings.json, the same file the website renders its Policy page from. */
    private static List<Setting> load() {
        try (java.io.InputStream in = PolicyCatalog.class.getResourceAsStream("/policy-settings.json")) {
            if (in == null) {
                throw new IllegalStateException("policy-settings.json is missing from the plugin jar");
            }
            com.google.gson.JsonArray array = com.google.gson.JsonParser.parseString(
                    new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonArray();
            List<Setting> list = new java.util.ArrayList<>();
            for (com.google.gson.JsonElement element : array) {
                com.google.gson.JsonObject o = element.getAsJsonObject();
                List<String> choices = new java.util.ArrayList<>();
                if (o.has("choices")) {
                    o.getAsJsonArray("choices").forEach(c -> choices.add(c.getAsString()));
                }
                list.add(new Setting(o.get("key").getAsString(), o.get("group").getAsString(),
                        o.get("label").getAsString(), o.get("help").getAsString(),
                        Type.valueOf(o.get("type").getAsString().toUpperCase(java.util.Locale.ROOT)),
                        o.get("default").getAsString(), List.copyOf(choices),
                        o.has("min") ? o.get("min").getAsLong() : 0, o.has("max") ? o.get("max").getAsLong() : 0));
            }
            return List.copyOf(list);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Could not read policy-settings.json", exception);
        }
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
