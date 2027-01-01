package com.larpsmp.moneyevent.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.larpsmp.moneyevent.auth.AuthConfig;
import com.larpsmp.moneyevent.wallet.TestDatabaseSupport;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Test;

/** A stalled database must fail fast instead of freezing whatever thread asked. */
class DataSourceTimeoutTest {

    private static AuthConfig.DatabaseConfig withTimeouts(AuthConfig.DatabaseConfig base, long connectionMs, long statementMs) {
        return new AuthConfig.DatabaseConfig(base.jdbcUrl(), base.username(), base.password(), 1, connectionMs,
                AuthConfig.DatabaseConfig.DEFAULT_MAX_LIFETIME_MS, AuthConfig.DatabaseConfig.DEFAULT_KEEPALIVE_MS,
                AuthConfig.DatabaseConfig.DEFAULT_SOCKET_TIMEOUT_SECONDS, statementMs);
    }

    @Test
    void aRunawayStatementIsCancelledByTheStatementTimeout() throws Exception {
        AuthConfig.DatabaseConfig base = TestDatabaseSupport.resolveDatabaseConfig();
        assumeTrue(base != null, "test database not available");
        try (HikariDataSource pool = DataSourceFactory.create(withTimeouts(base, 2_000, 500));
             Connection connection = pool.getConnection();
             Statement statement = connection.createStatement()) {
            long start = System.nanoTime();
            SQLException failure = assertThrows(SQLException.class, () -> statement.execute("SELECT pg_sleep(5)"));
            long elapsedMs = (System.nanoTime() - start) / 1_000_000;
            assertEquals("57014", failure.getSQLState(), "query_canceled");
            assertTrue(elapsedMs < 3_000, "cancelled after " + elapsedMs + " ms");
        }
    }

    @Test
    void anExhaustedPoolGivesUpQuicklyInsteadOfWaitingForever() throws Exception {
        AuthConfig.DatabaseConfig base = TestDatabaseSupport.resolveDatabaseConfig();
        assumeTrue(base != null, "test database not available");
        try (HikariDataSource pool = DataSourceFactory.create(withTimeouts(base, 600, 5_000));
             Connection held = pool.getConnection()) {
            long start = System.nanoTime();
            assertThrows(SQLException.class, pool::getConnection);
            long elapsedMs = (System.nanoTime() - start) / 1_000_000;
            assertTrue(elapsedMs < 2_500, "gave up after " + elapsedMs + " ms");
            assertTrue(held.isValid(2));
        }
    }

    @Test
    void migrationsAreExemptFromTheStatementTimeout() throws Exception {
        AuthConfig.DatabaseConfig base = TestDatabaseSupport.resolveDatabaseConfig();
        assumeTrue(base != null, "test database not available");
        try (HikariDataSource pool = DataSourceFactory.create(withTimeouts(base, 2_000, 300));
             Connection connection = pool.getConnection()) {
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET LOCAL statement_timeout = 0");
                statement.execute("SELECT pg_sleep(0.6)"); // longer than the pool's 300 ms
            }
            connection.rollback();
        }
    }
}
