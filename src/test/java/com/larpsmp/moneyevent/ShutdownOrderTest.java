package com.larpsmp.moneyevent;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * H5 guard. The plugin cannot be enabled in a unit test, so this pins the one ordering that protects
 * players' gear: on disable the event services must still be reachable while account bodies are flushed
 * (the frozen-body source reads them), otherwise a server stop during Gladiators or the finale saves the
 * event kit over the real inventory.
 */
class ShutdownOrderTest {

    @Test
    void eventServicesAreReleasedOnlyAfterPlayerBodiesAreFlushed() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/larpsmp/moneyevent/MoneyEventPlugin.java"));
        int disable = source.indexOf("public void onDisable()");
        assertTrue(disable > 0, "onDisable not found");
        String body = source.substring(disable);
        int flush = body.indexOf("Flushed account body for");
        int gladiatorReleased = body.indexOf("gladiatorService = null;");
        int finaleReleased = body.indexOf("finaleService = null;");
        assertTrue(flush > 0 && gladiatorReleased > 0 && finaleReleased > 0, "markers missing");
        assertTrue(gladiatorReleased > flush, "gladiatorService is nulled before bodies are flushed");
        assertTrue(finaleReleased > flush, "finaleService is nulled before bodies are flushed");
    }
}
