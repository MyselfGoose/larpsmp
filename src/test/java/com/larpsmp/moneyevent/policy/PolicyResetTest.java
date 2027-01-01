package com.larpsmp.moneyevent.policy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.larpsmp.moneyevent.wallet.TestDatabaseSupport;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

class PolicyResetTest {

    @Test
    void settingDefaultRemovesTheStoredOverride() throws Exception {
        try (TestDatabaseSupport.Fixture fixture = TestDatabaseSupport.open("PolicyResetTest")) {
            assumeTrue(fixture != null, "Postgres unavailable");
            PolicyRepository repository = new PolicyRepository(fixture.dataSource());
            PolicyService service = new PolicyService(repository, Logger.getLogger("PolicyResetTest"));
            String key = "admin.self.money";
            String defaultValue = PolicyCatalog.find(key).orElseThrow().defaultValue();
            String other = defaultValue.equals("allow") ? "deny" : "allow";

            assertEquals(other, service.set(key, other, null).orElseThrow());
            assertEquals(other, service.text(key));
            assertEquals(other, repository.loadAll().get(key));

            assertEquals(defaultValue, service.set(key, "default", null).orElseThrow());
            assertEquals(defaultValue, service.text(key));
            assertFalse(repository.loadAll().containsKey(key), "the override row should be gone");

            // Resetting a setting that has no override is harmless.
            assertEquals(defaultValue, service.set(key, " Default ", null).orElseThrow());
            // An unknown key is still refused.
            assertFalse(service.set("no.such.key", "default", null).isPresent());
        }
    }
}
