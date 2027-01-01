package com.larpsmp.moneyevent.webqueue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/**
 * The allowlist of web command types, loaded from {@code web-commands.json} (shared with the website).
 *
 * <p>Every parameter is validated here against its declared kind before anything reaches the game.
 * The plugin never executes free-form command text from the web: {@code /larp} arguments are built
 * from the manifest template, one validated token per placeholder.
 */
public final class WebCommandCatalog {

    public enum Capability {
        SELF, CAPTAIN, ADMIN_UNELEVATED, ADMIN, OPERATOR;

        static Capability parse(String raw) {
            return switch (raw) {
                case "self" -> SELF;
                case "captain" -> CAPTAIN;
                case "admin_unelevated" -> ADMIN_UNELEVATED;
                case "admin" -> ADMIN;
                case "operator" -> OPERATOR;
                default -> throw new IllegalArgumentException("Unknown capability: " + raw);
            };
        }
    }

    public enum ParamKind { USERNAME, TOKEN, INT, ENUM, TEXT, UUID, INSTANT, TIMEZONE }

    public record ParamSpec(String name, ParamKind kind, boolean optional, long min, long max,
                            List<String> values, int maxLength) {
    }

    public record CommandSpec(
            String type,
            Capability capability,
            boolean stepUp,
            Map<String, Long> stepUpOver,
            int ttlSeconds,
            @Nullable String handler,
            List<String> argsTemplate,
            Map<String, ParamSpec> params,
            Set<String> secretFields,
            boolean reasonRequired,
            @Nullable String targetParam
    ) {
        public boolean isLarpArgs() {
            return handler == null;
        }

        /**
         * Step-up requirement including who is acting: a money change aimed at the acting admin's own
         * account always needs a fresh code, so a competing admin cannot pay themselves in small steps.
         */
        public boolean requiresStepUp(Map<String, Object> validated, @Nullable String actorUsername) {
            if (requiresStepUp(validated)) {
                return true;
            }
            if (actorUsername == null || targetParam == null || !"money".equals(handler)) {
                return false;
            }
            return validated.get(targetParam) instanceof String target && target.equalsIgnoreCase(actorUsername);
        }

        /** Step-up requirement for these validated params. */
        public boolean requiresStepUp(Map<String, Object> validated) {
            if (stepUp) {
                return true;
            }
            for (Map.Entry<String, Long> over : stepUpOver.entrySet()) {
                Object value = validated.get(over.getKey());
                if (value instanceof Long number && number > over.getValue()) {
                    return true;
                }
            }
            return false;
        }
    }

    /** Thrown when a payload fails validation. The message is safe to show the admin. */
    public static final class InvalidPayloadException extends Exception {
        public InvalidPayloadException(String message) {
            super(message);
        }
    }

    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_]{1,16}$");
    private static final Pattern TOKEN = Pattern.compile("^[A-Za-z0-9_-]{1,32}$");
    private static final Pattern TEXT_FORBIDDEN = Pattern.compile("[\\p{Cntrl}\\u00A7]");
    public static final int MAX_REASON_LENGTH = 200;

    private final int protocol;
    private final Map<String, CommandSpec> commands;

    private WebCommandCatalog(int protocol, Map<String, CommandSpec> commands) {
        this.protocol = protocol;
        this.commands = Collections.unmodifiableMap(commands);
    }

    public static WebCommandCatalog loadBundled() {
        try (InputStream in = WebCommandCatalog.class.getResourceAsStream("/web-commands.json")) {
            if (in == null) {
                throw new IllegalStateException("web-commands.json missing from the plugin JAR");
            }
            return parse(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read web-commands.json", exception);
        }
    }

    static WebCommandCatalog parse(JsonObject root) {
        int protocol = root.get("protocol").getAsInt();
        Map<String, CommandSpec> commands = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("commands").entrySet()) {
            String type = entry.getKey();
            JsonObject spec = entry.getValue().getAsJsonObject();
            Map<String, ParamSpec> params = new LinkedHashMap<>();
            JsonObject paramsJson = spec.has("params") ? spec.getAsJsonObject("params") : new JsonObject();
            for (Map.Entry<String, JsonElement> param : paramsJson.entrySet()) {
                JsonObject p = param.getValue().getAsJsonObject();
                List<String> values = new ArrayList<>();
                if (p.has("values")) {
                    p.getAsJsonArray("values").forEach(v -> values.add(v.getAsString()));
                }
                params.put(param.getKey(), new ParamSpec(
                        param.getKey(),
                        ParamKind.valueOf(p.get("kind").getAsString().toUpperCase(Locale.ROOT)),
                        p.has("optional") && p.get("optional").getAsBoolean(),
                        p.has("min") ? p.get("min").getAsLong() : Long.MIN_VALUE,
                        p.has("max") ? p.get("max").getAsLong() : Long.MAX_VALUE,
                        List.copyOf(values),
                        p.has("max") ? (int) Math.min(Integer.MAX_VALUE, p.get("max").getAsLong()) : 32));
            }
            List<String> args = new ArrayList<>();
            if (spec.has("args")) {
                spec.getAsJsonArray("args").forEach(a -> args.add(a.getAsString()));
            }
            // Mark params referenced as optional in the template.
            for (String token : args) {
                if (token.startsWith("$") && token.endsWith("?")) {
                    String name = token.substring(1, token.length() - 1);
                    ParamSpec p = params.get(name);
                    if (p != null && !p.optional()) {
                        params.put(name, new ParamSpec(p.name(), p.kind(), true, p.min(), p.max(), p.values(), p.maxLength()));
                    }
                }
            }
            Map<String, Long> stepUpOver = new LinkedHashMap<>();
            if (spec.has("stepUpOver")) {
                for (Map.Entry<String, JsonElement> over : spec.getAsJsonObject("stepUpOver").entrySet()) {
                    stepUpOver.put(over.getKey(), over.getValue().getAsLong());
                }
            }
            List<String> secrets = new ArrayList<>();
            if (spec.has("secret")) {
                spec.getAsJsonArray("secret").forEach(s -> secrets.add(s.getAsString()));
            }
            CommandSpec commandSpec = new CommandSpec(
                    type,
                    Capability.parse(spec.get("cap").getAsString()),
                    spec.has("stepUp") && spec.get("stepUp").getAsBoolean(),
                    Map.copyOf(stepUpOver),
                    spec.has("ttl") ? spec.get("ttl").getAsInt() : 60,
                    spec.has("handler") ? spec.get("handler").getAsString() : null,
                    List.copyOf(args),
                    Collections.unmodifiableMap(params),
                    Set.copyOf(secrets),
                    spec.has("reasonRequired") && spec.get("reasonRequired").getAsBoolean(),
                    spec.has("target") ? spec.get("target").getAsString() : null);
            if (commandSpec.handler() == null && commandSpec.argsTemplate().isEmpty()) {
                throw new IllegalStateException("Command " + type + " has neither handler nor args");
            }
            commands.put(type, commandSpec);
        }
        return new WebCommandCatalog(protocol, commands);
    }

    public int protocol() {
        return protocol;
    }

    public Optional<CommandSpec> find(String type) {
        return Optional.ofNullable(commands.get(type));
    }

    public Map<String, CommandSpec> all() {
        return commands;
    }

    /**
     * Validate a payload against the spec. Unknown fields are rejected so the web cannot smuggle data.
     *
     * @return validated values: Long for INT, UUID for UUID, Instant for INSTANT, String otherwise
     */
    public static Map<String, Object> validate(CommandSpec spec, @Nullable JsonObject payload)
            throws InvalidPayloadException {
        JsonObject body = payload == null ? new JsonObject() : payload;
        for (String key : body.keySet()) {
            if (!spec.params().containsKey(key)) {
                throw new InvalidPayloadException("Unexpected field '" + key + "'");
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (ParamSpec param : spec.params().values()) {
            JsonElement raw = body.get(param.name());
            if (raw == null || raw.isJsonNull() || (raw.isJsonPrimitive() && raw.getAsString().isEmpty())) {
                if (!param.optional()) {
                    throw new InvalidPayloadException("Missing field '" + param.name() + "'");
                }
                continue;
            }
            if (!raw.isJsonPrimitive()) {
                throw new InvalidPayloadException("Field '" + param.name() + "' must be a scalar");
            }
            out.put(param.name(), validateValue(param, raw.getAsJsonPrimitive().getAsString()));
        }
        return out;
    }

    private static Object validateValue(ParamSpec param, String raw) throws InvalidPayloadException {
        String value = raw.trim();
        switch (param.kind()) {
            case USERNAME -> {
                if (!USERNAME.matcher(value).matches()) {
                    throw new InvalidPayloadException("'" + param.name() + "' is not a valid username");
                }
                return value;
            }
            case TOKEN -> {
                if (!TOKEN.matcher(value).matches() || value.length() > param.maxLength()) {
                    throw new InvalidPayloadException("'" + param.name() + "' must be letters, digits, - or _ (max "
                            + Math.min(32, param.maxLength()) + ")");
                }
                return value;
            }
            case INT -> {
                long number;
                try {
                    number = Long.parseLong(value);
                } catch (NumberFormatException exception) {
                    throw new InvalidPayloadException("'" + param.name() + "' must be a whole number");
                }
                if (number < param.min() || number > param.max()) {
                    throw new InvalidPayloadException("'" + param.name() + "' must be between " + param.min()
                            + " and " + param.max());
                }
                return number;
            }
            case ENUM -> {
                String lowered = value.toLowerCase(Locale.ROOT);
                if (!param.values().contains(lowered)) {
                    throw new InvalidPayloadException("'" + param.name() + "' must be one of " + param.values());
                }
                return lowered;
            }
            case TEXT -> {
                if (value.isEmpty() || value.length() > param.maxLength() || TEXT_FORBIDDEN.matcher(value).find()) {
                    throw new InvalidPayloadException("'" + param.name() + "' must be 1-" + param.maxLength()
                            + " printable characters");
                }
                return value.replaceAll("\\s+", " ");
            }
            case UUID -> {
                try {
                    return java.util.UUID.fromString(value);
                } catch (IllegalArgumentException exception) {
                    throw new InvalidPayloadException("'" + param.name() + "' must be a UUID");
                }
            }
            case INSTANT -> {
                try {
                    return Instant.parse(value);
                } catch (DateTimeParseException exception) {
                    throw new InvalidPayloadException("'" + param.name() + "' must be an ISO-8601 instant");
                }
            }
            case TIMEZONE -> {
                try {
                    return ZoneId.of(value).getId();
                } catch (DateTimeException exception) {
                    throw new InvalidPayloadException("'" + param.name() + "' must be an IANA time zone");
                }
            }
            default -> throw new InvalidPayloadException("Unsupported parameter kind");
        }
    }

    /** Validate a free-text reason (optional unless the spec requires it). */
    public static @Nullable String validateReason(CommandSpec spec, @Nullable String reason)
            throws InvalidPayloadException {
        String trimmed = reason == null ? "" : reason.trim();
        if (trimmed.isEmpty()) {
            if (spec.reasonRequired()) {
                throw new InvalidPayloadException("A reason is required");
            }
            return null;
        }
        if (trimmed.length() > MAX_REASON_LENGTH || TEXT_FORBIDDEN.matcher(trimmed).find()) {
            throw new InvalidPayloadException("Reason must be at most " + MAX_REASON_LENGTH + " printable characters");
        }
        return trimmed.replaceAll("\\s+", " ");
    }

    /** Build the exact /larp argument list for a larp-args spec from validated values. */
    public static String[] buildLarpArgs(CommandSpec spec, Map<String, Object> validated) {
        List<String> args = new ArrayList<>();
        for (String token : spec.argsTemplate()) {
            if (!token.startsWith("$")) {
                args.add(token);
                continue;
            }
            boolean optional = token.endsWith("?");
            boolean text = token.endsWith("*");
            String name = token.substring(1, optional || text ? token.length() - 1 : token.length());
            Object value = validated.get(name);
            if (value == null) {
                if (optional) {
                    continue;
                }
                throw new IllegalStateException("Validated payload missing " + name);
            }
            if (text) {
                for (String word : value.toString().split(" ")) {
                    if (!word.isEmpty()) {
                        args.add(word);
                    }
                }
            } else {
                args.add(value.toString());
            }
        }
        return args.toArray(String[]::new);
    }

    /** The manifest summary published in the heartbeat: type → {cap, stepUp}. */
    public JsonObject supportedCommandsJson() {
        JsonObject out = new JsonObject();
        for (CommandSpec spec : commands.values()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("version", 1);
            out.add(spec.type(), entry);
        }
        return out;
    }

    static @Nullable UUID parseUuidOrNull(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
