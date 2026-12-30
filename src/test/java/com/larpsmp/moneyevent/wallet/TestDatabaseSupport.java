package com.larpsmp.moneyevent.wallet;

import com.larpsmp.moneyevent.auth.AccountRepository;
import com.larpsmp.moneyevent.auth.AuthConfig;
import com.larpsmp.moneyevent.config.EnvSettings;
import com.larpsmp.moneyevent.db.DataSourceFactory;
import com.larpsmp.moneyevent.db.MigrationRunner;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

public final class TestDatabaseSupport {

    private TestDatabaseSupport() {
    }

    /**
     * Database tests run only against a dedicated, disposable database whose name ends in
     * {@code _test}. Fixture cleanup deletes ledger and settlement rows broadly, so pointing the
     * suite at the dev or production database would destroy real history.
     */
    public static final String TEST_JDBC_URL_KEY = "LARPSMP_TEST_JDBC_URL";
    public static final String DEFAULT_TEST_JDBC_URL = "jdbc:postgresql://127.0.0.1:5433/larpsmp_test";
    private static final java.util.regex.Pattern SAFE_DB_NAME =
            java.util.regex.Pattern.compile("[a-z0-9_]+_test");

    /**
     * @return null when Postgres is unreachable
     * @throws IllegalStateException when the configured database is not a {@code *_test} database
     */
    public static AuthConfig.DatabaseConfig resolveDatabaseConfig() {
        EnvSettings env = EnvSettings.load();
        String jdbcUrl = env.get(TEST_JDBC_URL_KEY, DEFAULT_TEST_JDBC_URL);
        requireTestDatabase(jdbcUrl);
        String[][] candidates = {
                {env.get("LARPSMP_DB_USER", "larpsmp"), env.get("LARPSMP_DB_PASSWORD", "larpsmp")},
                {"goose", "larpsmp"}
        };
        for (String[] candidate : candidates) {
            if (probe(jdbcUrl, candidate[0], candidate[1])) {
                return new AuthConfig.DatabaseConfig(jdbcUrl, candidate[0], candidate[1], 2);
            }
        }
        return null;
    }

    /** Fails unless the JDBC URL names a database ending in {@code _test}. */
    public static void requireTestDatabase(String jdbcUrl) {
        String name = databaseName(jdbcUrl);
        if (!SAFE_DB_NAME.matcher(name).matches()) {
            throw new IllegalStateException("Refusing to run database tests against '" + name
                    + "': set " + TEST_JDBC_URL_KEY + " to a disposable database whose name ends in"
                    + " _test (default " + DEFAULT_TEST_JDBC_URL + ").");
        }
    }

    /** Extracts the database name from a {@code jdbc:postgresql://host:port/name?params} URL. */
    public static String databaseName(String jdbcUrl) {
        String prefix = "jdbc:postgresql://";
        if (jdbcUrl == null || !jdbcUrl.startsWith(prefix)) {
            return "";
        }
        String rest = jdbcUrl.substring(prefix.length());
        int slash = rest.indexOf('/');
        if (slash < 0) {
            return "";
        }
        String name = rest.substring(slash + 1);
        int query = name.indexOf('?');
        return query < 0 ? name : name.substring(0, query);
    }

    /** True when the database accepts the credentials; creates a missing {@code *_test} database. */
    private static boolean probe(String jdbcUrl, String user, String password) {
        try (Connection connection = java.sql.DriverManager.getConnection(jdbcUrl, user, password)) {
            return connection.isValid(3);
        } catch (java.sql.SQLException exception) {
            if (!"3D000".equals(exception.getSQLState())) {
                return false;
            }
        }
        // Database does not exist yet: create it (the name was validated as *_test above).
        String name = databaseName(jdbcUrl);
        String maintenanceUrl = jdbcUrl.replaceFirst("/" + name + "(\\?|$)", "/postgres$1");
        try (Connection connection = java.sql.DriverManager.getConnection(maintenanceUrl, user, password);
             java.sql.Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + name);
        } catch (java.sql.SQLException exception) {
            return false;
        }
        try (Connection connection = java.sql.DriverManager.getConnection(jdbcUrl, user, password)) {
            return connection.isValid(3);
        } catch (java.sql.SQLException exception) {
            return false;
        }
    }

    public static Fixture open(String testName) throws Exception {
        AuthConfig.DatabaseConfig config = resolveDatabaseConfig();
        if (config == null) {
            return null;
        }
        HikariDataSource dataSource = DataSourceFactory.create(config);
        new MigrationRunner(dataSource, Logger.getLogger(testName)).migrate();
        scrubOrphanedLedgerRows(dataSource);
        AccountRepository accounts = new AccountRepository(dataSource);
        JdbcMoneyRepository moneyRepository = new JdbcMoneyRepository(dataSource);
        MoneyService money = new MoneyService(accounts, moneyRepository, message -> { });
        return new Fixture(dataSource, accounts, moneyRepository, money, new ArrayList<>());
    }

    private static void scrubOrphanedLedgerRows(HikariDataSource dataSource) throws Exception {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     """
                     DELETE FROM wallet_transactions
                     WHERE source_account_id IS NULL
                       AND destination_account_id IS NULL
                       AND actor_account_id IS NULL
                     """)) {
            statement.executeUpdate();
        }
    }

    public static final class Fixture implements AutoCloseable {
        private final HikariDataSource dataSource;
        private final AccountRepository accounts;
        private final JdbcMoneyRepository moneyRepository;
        private final MoneyService money;
        private final List<UUID> minecraftUuids;
        private final List<String> usernames = new ArrayList<>();

        Fixture(
                HikariDataSource dataSource,
                AccountRepository accounts,
                JdbcMoneyRepository moneyRepository,
                MoneyService money,
                List<UUID> minecraftUuids) {
            this.dataSource = dataSource;
            this.accounts = accounts;
            this.moneyRepository = moneyRepository;
            this.money = money;
            this.minecraftUuids = minecraftUuids;
        }

        public AccountRepository accounts() {
            return accounts;
        }

        public JdbcMoneyRepository moneyRepository() {
            return moneyRepository;
        }

        public MoneyService money() {
            return money;
        }

        public HikariDataSource dataSource() {
            return dataSource;
        }

        public RegisteredPlayer register(String username) throws Exception {
            UUID minecraftUuid = UUID.randomUUID();
            String unique = username.toLowerCase(java.util.Locale.ROOT)
                    + "_"
                    + Integer.toHexString(minecraftUuid.hashCode());
            accounts.createAccountWithIdentity(
                    unique,
                    unique + "@example.com",
                    "test-hash",
                    minecraftUuid,
                    username);
            minecraftUuids.add(minecraftUuid);
            usernames.add(unique);
            // Return the LarpSMP account username (authoritative display / lookup name).
            return new RegisteredPlayer(minecraftUuid, unique);
        }

        /**
         * Registers an account, marks it as competitor, and grants the one-time starting balance
         * (simulates first team assignment without requiring a team).
         */
        public RegisteredPlayer registerCompetitor(String username) throws Exception {
            RegisteredPlayer player = register(username);
            var account = accounts.findByUsername(player.username()).orElseThrow();
            try (java.sql.Connection connection = dataSource.getConnection();
                 java.sql.PreparedStatement statement = connection.prepareStatement(
                         """
                         INSERT INTO account_participation (account_id, competitor, spectator, updated_at)
                         VALUES (?, TRUE, FALSE, NOW())
                         ON CONFLICT (account_id) DO UPDATE
                         SET competitor = TRUE, spectator = FALSE, updated_at = NOW()
                         """)) {
                statement.setObject(1, account.id());
                statement.executeUpdate();
            }
            money.grantCompetitorStartingBalanceIfNeeded(account.id());
            return player;
        }

        public UUID accountId(RegisteredPlayer player) throws Exception {
            return accounts.findByUsername(player.username()).orElseThrow().id();
        }

        @Override
        public void close() throws Exception {
            money.close();
            try (Connection connection = dataSource.getConnection()) {
                // Ledger rows use ON DELETE SET NULL, so delete them explicitly or they
                // linger and poison later tests that scan wallet_transactions.
                for (String username : usernames) {
                    try (PreparedStatement statement = connection.prepareStatement(
                            """
                            DELETE FROM combat_kills
                            WHERE victim_account_id IN (SELECT id FROM accounts WHERE username = ?)
                               OR killer_account_id IN (SELECT id FROM accounts WHERE username = ?)
                            """)) {
                        statement.setString(1, username);
                        statement.setString(2, username);
                        statement.executeUpdate();
                    }
                    try (PreparedStatement statement = connection.prepareStatement(
                            """
                            DELETE FROM account_plugin_admins
                            WHERE account_id IN (SELECT id FROM accounts WHERE username = ?)
                            """)) {
                        statement.setString(1, username);
                        statement.executeUpdate();
                    }
                    try (PreparedStatement statement = connection.prepareStatement(
                            """
                            DELETE FROM account_server_operators
                            WHERE account_id IN (SELECT id FROM accounts WHERE username = ?)
                            """)) {
                        statement.setString(1, username);
                        statement.executeUpdate();
                    }
                    try (PreparedStatement statement = connection.prepareStatement(
                            """
                            DELETE FROM account_participation
                            WHERE account_id IN (SELECT id FROM accounts WHERE username = ?)
                            """)) {
                        statement.setString(1, username);
                        statement.executeUpdate();
                    }
                    try (PreparedStatement statement = connection.prepareStatement(
                            """
                            DELETE FROM economy_kill_money_event_participants
                            WHERE account_id IN (SELECT id FROM accounts WHERE username = ?)
                            """)) {
                        statement.setString(1, username);
                        statement.executeUpdate();
                    }
                    try (PreparedStatement statement = connection.prepareStatement(
                            """
                            DELETE FROM economy_kill_money_player_overrides
                            WHERE account_id IN (SELECT id FROM accounts WHERE username = ?)
                            """)) {
                        statement.setString(1, username);
                        statement.executeUpdate();
                    }
                    try (PreparedStatement statement = connection.prepareStatement(
                            """
                            DELETE FROM wallet_transactions
                            WHERE source_account_id IN (SELECT id FROM accounts WHERE username = ?)
                               OR destination_account_id IN (SELECT id FROM accounts WHERE username = ?)
                               OR actor_account_id IN (SELECT id FROM accounts WHERE username = ?)
                               OR parent_transaction_id IN (
                                    SELECT id FROM wallet_transactions wt2
                                    WHERE wt2.source_account_id IN (SELECT id FROM accounts WHERE username = ?)
                                       OR wt2.destination_account_id IN (SELECT id FROM accounts WHERE username = ?)
                               )
                            """)) {
                        statement.setString(1, username);
                        statement.setString(2, username);
                        statement.setString(3, username);
                        statement.setString(4, username);
                        statement.setString(5, username);
                        statement.executeUpdate();
                    }
                }
                try (PreparedStatement settlements = connection.prepareStatement(
                        "DELETE FROM economy_settlements WHERE created_at > NOW() - INTERVAL '1 day'")) {
                    // Best-effort: settlement rows are keyed by external ids, not accounts.
                    settlements.executeUpdate();
                }
                for (UUID minecraftUuid : minecraftUuids) {
                    try (PreparedStatement statement = connection.prepareStatement(
                            "DELETE FROM account_minecraft_identities WHERE minecraft_uuid = ?")) {
                        statement.setObject(1, minecraftUuid);
                        statement.executeUpdate();
                    }
                }
                for (String username : usernames) {
                    try (PreparedStatement statement = connection.prepareStatement(
                            "DELETE FROM accounts WHERE username = ?")) {
                        statement.setString(1, username);
                        statement.executeUpdate();
                    }
                }
                try (PreparedStatement orphans = connection.prepareStatement(
                        """
                        DELETE FROM wallet_transactions
                        WHERE source_account_id IS NULL
                          AND destination_account_id IS NULL
                          AND actor_account_id IS NULL
                        """)) {
                    orphans.executeUpdate();
                }
            } finally {
                dataSource.close();
            }
        }
    }

    public record RegisteredPlayer(UUID minecraftUuid, String username) {
    }
}
