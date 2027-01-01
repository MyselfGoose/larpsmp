package com.larpsmp.moneyevent.webqueue;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.larpsmp.moneyevent.webqueue.WebCommandCatalog.CommandSpec;
import com.larpsmp.moneyevent.webqueue.WebCommandCatalog.InvalidPayloadException;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class WebCommandCatalogTest {

    private final WebCommandCatalog catalog = WebCommandCatalog.loadBundled();

    private CommandSpec spec(String type) {
        return catalog.find(type).orElseThrow();
    }

    private static JsonObject json(String raw) {
        return JsonParser.parseString(raw).getAsJsonObject();
    }

    @Test
    void everyTemplatePlaceholderHasAParamAndEveryHandlerIsKnown() {
        var handlers = java.util.Set.of("money", "mfa_request", "mfa_verify", "self_revoke_all", "sessions_revoke",
                "captain_auction_rep", "schedule_upsert", "schedule_delete", "competition_timezone", "cutoff_set",
                "cutoff_now", "results_publish", "policy_set");
        JsonObject supported = catalog.supportedCommandsJson();
        assertTrue(supported.size() > 60, "manifest should cover the admin command matrix");
        for (String type : supported.keySet()) {
            CommandSpec spec = spec(type);
            if (spec.isLarpArgs()) {
                assertFalse(spec.argsTemplate().isEmpty(), type);
                for (String token : spec.argsTemplate()) {
                    if (token.startsWith("$")) {
                        String name = token.replaceAll("^\\$|[?*]$", "");
                        assertTrue(spec.params().containsKey(name), type + " template uses unknown " + name);
                    }
                }
            } else {
                assertTrue(handlers.contains(spec.handler()), type + " has unknown handler " + spec.handler());
            }
            if (spec.type().startsWith("money.")) {
                assertTrue(spec.reasonRequired(), type + " must require a reason");
            }
            assertTrue(spec.ttlSeconds() > 0 && spec.ttlSeconds() <= 300, type + " ttl");
        }
    }

    @Test
    void rejectsUnknownMissingAndMalformedFields() {
        CommandSpec give = spec("money.give");
        assertThrows(InvalidPayloadException.class, () -> WebCommandCatalog.validate(give, json("{\"player\":\"a\"}")));
        assertThrows(InvalidPayloadException.class,
                () -> WebCommandCatalog.validate(give, json("{\"player\":\"a\",\"amount\":1,\"extra\":1}")));
        assertThrows(InvalidPayloadException.class,
                () -> WebCommandCatalog.validate(give, json("{\"player\":\"a b\",\"amount\":1}")));
        assertThrows(InvalidPayloadException.class,
                () -> WebCommandCatalog.validate(give, json("{\"player\":\"a\",\"amount\":0}")));
        assertThrows(InvalidPayloadException.class,
                () -> WebCommandCatalog.validate(give, json("{\"player\":\"a\",\"amount\":\"1.5\"}")));
        assertThrows(InvalidPayloadException.class,
                () -> WebCommandCatalog.validate(give, json("{\"player\":{\"x\":1},\"amount\":1}")));
    }

    @Test
    void stepUpThresholdAppliesAboveTheConfiguredAmount() throws Exception {
        CommandSpec give = spec("money.give");
        assertFalse(give.requiresStepUp(WebCommandCatalog.validate(give, json("{\"player\":\"a\",\"amount\":100}"))));
        assertTrue(give.requiresStepUp(WebCommandCatalog.validate(give, json("{\"player\":\"a\",\"amount\":101}"))));
        CommandSpec set = spec("money.set");
        assertTrue(set.requiresStepUp(Map.of()));
    }

    @Test
    void smallMoneyChangeAimedAtTheActingAdminStillNeedsStepUp() throws Exception {
        CommandSpec give = spec("money.give");
        Map<String, Object> self = WebCommandCatalog.validate(give, json("{\"player\":\"Boss\",\"amount\":10}"));
        assertTrue(give.requiresStepUp(self, "boss"));
        assertFalse(give.requiresStepUp(self, "someoneElse"));
        assertFalse(give.requiresStepUp(self, null));
        CommandSpec take = spec("money.take");
        assertTrue(take.requiresStepUp(WebCommandCatalog.validate(take, json("{\"player\":\"boss\",\"amount\":1}")), "Boss"));
    }

    @Test
    void reasonIsTrimmedBoundedAndFreeOfControlCharacters() throws Exception {
        CommandSpec give = spec("money.give");
        assertThrows(InvalidPayloadException.class, () -> WebCommandCatalog.validateReason(give, "  "));
        assertThrows(InvalidPayloadException.class, () -> WebCommandCatalog.validateReason(give, "a\nb"));
        assertThrows(InvalidPayloadException.class, () -> WebCommandCatalog.validateReason(give, "§cfake"));
        assertThrows(InvalidPayloadException.class, () -> WebCommandCatalog.validateReason(give, "x".repeat(201)));
        assertEquals("prize for event", WebCommandCatalog.validateReason(give, "  prize   for event "));
    }

    @Test
    void larpArgumentsAreBuiltOnlyFromValidatedTokens() throws Exception {
        CommandSpec start = spec("capture.start");
        assertArrayEquals(new String[] {"capture", "start"},
                WebCommandCatalog.buildLarpArgs(start, WebCommandCatalog.validate(start, json("{}"))));
        assertArrayEquals(new String[] {"capture", "start", "mid"},
                WebCommandCatalog.buildLarpArgs(start, WebCommandCatalog.validate(start, json("{\"point\":\"mid\"}"))));
        assertThrows(InvalidPayloadException.class,
                () -> WebCommandCatalog.validate(start, json("{\"point\":\"mid stop\"}")));
        assertThrows(InvalidPayloadException.class,
                () -> WebCommandCatalog.validate(start, json("{\"point\":\"../x\"}")));
    }
}
