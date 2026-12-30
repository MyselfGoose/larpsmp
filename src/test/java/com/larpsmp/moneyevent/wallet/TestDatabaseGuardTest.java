package com.larpsmp.moneyevent.wallet;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** Database tests must never run against the dev or production database (their cleanup is broad). */
class TestDatabaseGuardTest {

    @Test
    void extractsDatabaseName() {
        assertEquals("larpsmp_test",
                TestDatabaseSupport.databaseName("jdbc:postgresql://127.0.0.1:5433/larpsmp_test"));
        assertEquals("larpsmp_test",
                TestDatabaseSupport.databaseName("jdbc:postgresql://db:5432/larpsmp_test?sslmode=disable"));
        assertEquals("", TestDatabaseSupport.databaseName("jdbc:mysql://x/y"));
    }

    @Test
    void refusesNonTestDatabases() {
        assertThrows(IllegalStateException.class, () ->
                TestDatabaseSupport.requireTestDatabase("jdbc:postgresql://127.0.0.1:5433/larpsmp"));
        assertThrows(IllegalStateException.class, () ->
                TestDatabaseSupport.requireTestDatabase("jdbc:postgresql://127.0.0.1:5433/larpsmp_test_backup"));
        assertThrows(IllegalStateException.class, () ->
                TestDatabaseSupport.requireTestDatabase("jdbc:postgresql://127.0.0.1:5433/x;drop_test"));
    }

    @Test
    void acceptsTestDatabases() {
        assertDoesNotThrow(() ->
                TestDatabaseSupport.requireTestDatabase("jdbc:postgresql://127.0.0.1:5433/larpsmp_test"));
    }
}
