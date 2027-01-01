package com.larpsmp.moneyevent.policy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.larpsmp.moneyevent.webqueue.WebCommandCatalog;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PolicyCatalogTest {

    @Test
    void everyDefaultIsItselfValid() {
        for (PolicyCatalog.Setting setting : PolicyCatalog.all()) {
            assertTrue(setting.normalise(setting.defaultValue()).isPresent(), setting.key());
        }
    }

    @Test
    void valuesAreCheckedAgainstTheirType() {
        var money = PolicyCatalog.find(PolicyCatalog.SELF_MONEY).orElseThrow();
        assertEquals("deny", money.normalise(" DENY ").orElseThrow());
        assertFalse(money.normalise("maybe").isPresent());
        var window = PolicyCatalog.find(PolicyCatalog.MONEY_WINDOW_MINUTES).orElseThrow();
        assertFalse(window.normalise("0").isPresent());
        assertFalse(window.normalise("-5").isPresent());
        assertFalse(window.normalise("99999999999").isPresent());
        assertEquals("15", window.normalise("15").orElseThrow());
        assertFalse(PolicyCatalog.find(PolicyCatalog.LINK_TOTALS_AND_PLAYERS).orElseThrow().normalise("yes").isPresent());
    }

    @Test
    void aBadStoredValueFallsBackToTheDefaultSoItCanNeverWidenAccess() {
        PolicyService service = PolicyService.withValues(Map.of(
                PolicyCatalog.SELF_MONEY, "anything-goes",
                PolicyCatalog.MONEY_STEP_UP_OVER, "-1",
                "not.a.setting", "x"));
        assertEquals(PolicyService.Action.DENY, service.action(PolicyCatalog.SELF_MONEY));
        assertEquals(100, service.number(PolicyCatalog.MONEY_STEP_UP_OVER));
    }

    @Test
    void theWebCommandManifestOffersExactlyTheCatalogKeys() {
        var spec = WebCommandCatalog.loadBundled().find("policy.set").orElseThrow();
        var setting = spec.params().get("setting");
        Set<String> offered = new HashSet<>(setting.values());
        Set<String> actual = new HashSet<>();
        PolicyCatalog.all().forEach(s -> actual.add(s.key()));
        assertEquals(actual, offered);
    }
}
