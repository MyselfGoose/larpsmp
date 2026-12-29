package com.larpsmp.moneyevent.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.larpsmp.moneyevent.auth.AccountRepository;
import com.larpsmp.moneyevent.auth.AuthConfig;
import com.larpsmp.moneyevent.db.DataSourceFactory;
import com.larpsmp.moneyevent.db.MigrationRunner;
import com.larpsmp.moneyevent.wallet.TestDatabaseSupport;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * DB-gated tests for the public read model (WEB-E): standings semantics match /top, the views
 * expose no secrets, and a reader-style role can read views but not base secret tables.
 */
final class PublicReadModelTest {

    private AuthConfig.DatabaseConfig config;
    private HikariDataSource dataSource;
    private AccountRepository accounts;

    private final String suffix = Long.toHexString(System.nanoTime());
    private final String teamSlug = "rmteam_" + suffix;
    private UUID teamId;
    private UUID accountA; // richer, the killer
    private UUID accountB; // poorer, the victim
    private final List<UUID> minecraftUuids = new ArrayList<>();
    private final List<UUID> accountIds = new ArrayList<>();
    private final List<String> deathIds = new ArrayList<>();
    private String readerRole;

    @BeforeEach
    void setUp() throws Exception {
        config = TestDatabaseSupport.resolveDatabaseConfig();
        assumeTrue(config != null, "No reachable Postgres for public read model tests");
        dataSource = DataSourceFactory.create(config);
        new MigrationRunner(dataSource, Logger.getLogger("PublicReadModelTest")).migrate();
        accounts = new AccountRepository(dataSource);
        seedFixture();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (dataSource == null) {
            return;
        }
        try (Connection c = dataSource.getConnection()) {
            for (String deathId : deathIds) {
                exec(c, "DELETE FROM combat_kills WHERE death_id = ?", deathId);
            }
            for (UUID accountId : accountIds) {
                exec(c, "DELETE FROM combat_kills WHERE killer_account_id = ? OR victim_account_id = ?",
                        accountId, accountId);
                exec(c, "DELETE FROM team_memberships WHERE account_id = ?", accountId);
                exec(c, "DELETE FROM competitor_tiers WHERE account_id = ?", accountId);
                exec(c, "DELETE FROM account_participation WHERE account_id = ?", accountId);
                exec(c, "DELETE FROM wallets WHERE account_id = ?", accountId);
            }
            for (UUID uuid : minecraftUuids) {
                exec(c, "DELETE FROM account_minecraft_identities WHERE minecraft_uuid = ?", uuid);
            }
            for (UUID accountId : accountIds) {
                exec(c, "DELETE FROM accounts WHERE id = ?", accountId);
            }
            if (teamId != null) {
                exec(c, "DELETE FROM teams WHERE id = ?", teamId);
            }
        } finally {
            if (readerRole != null) {
                dropReaderRole();
            }
            dataSource.close();
        }
    }

    private void seedFixture() throws Exception {
        teamId = UUID.randomUUID();
        accountA = createAccount("rma_" + suffix);
        accountB = createAccount("rmb_" + suffix);
        try (Connection c = dataSource.getConnection()) {
            exec(c, "INSERT INTO teams (id, slug, display_name, color, sort_order) VALUES (?, ?, ?, ?, ?)",
                    teamId, teamSlug, "RM Team " + suffix, "#5555FF", 999);
            seedCompetitor(c, accountA, 500L, 1, 0);
            seedCompetitor(c, accountB, 300L, 2, 1);
            // Two normal (non-event, non-friendly-fire) kills by A on B.
            for (int i = 0; i < 2; i++) {
                String deathId = "rmdeath_" + suffix + "_" + i;
                deathIds.add(deathId);
                exec(c, "INSERT INTO combat_kills (death_id, victim_account_id, killer_account_id, cause, "
                                + "evidence, event_kill, friendly_fire, settlement_outcome, created_at) "
                                + "VALUES (?, ?, ?, 'MELEE', '{}', FALSE, FALSE, 'PAID', NOW())",
                        deathId, accountB, accountA);
            }
        }
    }

    private UUID createAccount(String username) throws Exception {
        UUID minecraftUuid = UUID.randomUUID();
        accounts.createAccountWithIdentity(
                username, username + "@example.com", "test-hash", minecraftUuid, username);
        minecraftUuids.add(minecraftUuid);
        UUID id = accounts.findByUsername(username).orElseThrow().id();
        accountIds.add(id);
        return id;
    }

    private void seedCompetitor(Connection c, UUID accountId, long balance, int tier, int memberOrder)
            throws SQLException {
        // createAccountWithIdentity already inserts an empty wallet, so set the balance here.
        exec(c, "UPDATE wallets SET balance = ?, starting_balance_granted = TRUE WHERE account_id = ?",
                balance, accountId);
        exec(c, "INSERT INTO account_participation (account_id, competitor, spectator) VALUES (?, TRUE, FALSE)",
                accountId);
        exec(c, "INSERT INTO team_memberships (team_id, account_id, sort_order) VALUES (?, ?, ?)",
                teamId, accountId, memberOrder);
        exec(c, "INSERT INTO competitor_tiers (account_id, tier) VALUES (?, ?)", accountId, tier);
    }

    @Test
    void playerStandingsMatchBalancesAndRankByWealth() throws Exception {
        long balanceA = queryLong(
                "SELECT balance FROM public_player_standings WHERE account_id = ?", accountA);
        long balanceB = queryLong(
                "SELECT balance FROM public_player_standings WHERE account_id = ?", accountB);
        long rankA = queryLong("SELECT rank FROM public_player_standings WHERE account_id = ?", accountA);
        long rankB = queryLong("SELECT rank FROM public_player_standings WHERE account_id = ?", accountB);

        assertEquals(500L, balanceA);
        assertEquals(300L, balanceB);
        assertTrue(rankA < rankB, "richer competitor ranks ahead (rankA=" + rankA + ", rankB=" + rankB + ")");
    }

    @Test
    void teamStandingsSumCompetitorWallets() throws Exception {
        long wealth = queryLong("SELECT wealth FROM public_team_standings WHERE team_id = ?", teamId);
        assertEquals(800L, wealth, "team wealth = sum of competitor members' balances");
    }

    @Test
    void killStandingsCountNormalKillsOnly() throws Exception {
        long killsA = queryLong("SELECT kills FROM public_kill_standings WHERE account_id = ?", accountA);
        assertEquals(2L, killsA);
        // The victim made no kills: absent from the kill board.
        boolean victimPresent = exists("SELECT 1 FROM public_kill_standings WHERE account_id = ?", accountB);
        assertFalse(victimPresent, "a player with no normal kills is not on the kill board");
    }

    @Test
    void eventAndFriendlyFireKillsExcluded() throws Exception {
        try (Connection c = dataSource.getConnection()) {
            String eventDeath = "rmdeath_event_" + suffix;
            String ffDeath = "rmdeath_ff_" + suffix;
            deathIds.add(eventDeath);
            deathIds.add(ffDeath);
            exec(c, "INSERT INTO combat_kills (death_id, victim_account_id, killer_account_id, cause, "
                            + "evidence, event_kill, friendly_fire, settlement_outcome, created_at) "
                            + "VALUES (?, ?, ?, 'MELEE', '{}', TRUE, FALSE, 'EVENT', NOW())",
                    eventDeath, accountB, accountA);
            exec(c, "INSERT INTO combat_kills (death_id, victim_account_id, killer_account_id, cause, "
                            + "evidence, event_kill, friendly_fire, settlement_outcome, created_at) "
                            + "VALUES (?, ?, ?, 'MELEE', '{}', FALSE, TRUE, 'NONE', NOW())",
                    ffDeath, accountB, accountA);
        }
        long killsA = queryLong("SELECT kills FROM public_kill_standings WHERE account_id = ?", accountA);
        assertEquals(2L, killsA, "event and friendly-fire kills must not count");
    }

    @Test
    void viewDefinitionsExposeNoSecrets() throws Exception {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT viewname, pg_get_viewdef(('public.' || viewname)::regclass) AS def "
                             + "FROM pg_views WHERE schemaname = 'public' AND viewname LIKE 'public\\_%'")) {
            try (ResultSet rs = ps.executeQuery()) {
                int count = 0;
                while (rs.next()) {
                    count++;
                    String def = rs.getString("def").toLowerCase(Locale.ROOT);
                    String name = rs.getString("viewname");
                    assertFalse(def.contains(".email") || def.contains(" email"),
                            name + " must not reference email");
                    assertFalse(def.contains("password_hash"), name + " must not reference password_hash");
                    assertFalse(def.contains("auth_email_challenges"), name + " must not join challenges");
                    assertFalse(def.contains("auth_remember_sessions"),
                            name + " must not join remember-me rows");
                }
                assertTrue(count >= 9, "expected the WEB-E public views to exist (found " + count + ")");
            }
        }
    }

    @Test
    void readerRoleReadsViewsButNotSecretTables() throws Exception {
        readerRole = "rmreader_" + suffix;
        String password = "reader-pw-" + suffix;
        try (Connection c = dataSource.getConnection(); var st = c.createStatement()) {
            st.execute("CREATE ROLE " + readerRole + " LOGIN PASSWORD '" + password + "'");
            st.execute("GRANT CONNECT ON DATABASE " + databaseName() + " TO " + readerRole);
            st.execute("GRANT USAGE ON SCHEMA public TO " + readerRole);
            st.execute("GRANT SELECT ON public_player_standings TO " + readerRole);
        }

        AuthConfig.DatabaseConfig readerConfig = new AuthConfig.DatabaseConfig(
                config.jdbcUrl(), readerRole, password, 1);
        try (HikariDataSource readerDs = DataSourceFactory.create(readerConfig)) {
            // Can read the granted view.
            try (Connection rc = readerDs.getConnection();
                 PreparedStatement ps = rc.prepareStatement("SELECT COUNT(*) FROM public_player_standings");
                 ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
            }
            // Denied on base secret tables.
            assertThrows(SQLException.class, () -> {
                try (Connection rc = readerDs.getConnection();
                     PreparedStatement ps = rc.prepareStatement("SELECT email FROM accounts LIMIT 1")) {
                    ps.executeQuery();
                }
            }, "reader must not read accounts");
            assertThrows(SQLException.class, () -> {
                try (Connection rc = readerDs.getConnection();
                     PreparedStatement ps = rc.prepareStatement(
                             "SELECT 1 FROM auth_remember_sessions LIMIT 1")) {
                    ps.executeQuery();
                }
            }, "reader must not read remember-me rows");
        }
    }

    private void dropReaderRole() throws Exception {
        try (Connection c = dataSource.getConnection(); var st = c.createStatement()) {
            st.execute("REVOKE ALL ON public_player_standings FROM " + readerRole);
            st.execute("REVOKE ALL ON SCHEMA public FROM " + readerRole);
            st.execute("REVOKE ALL ON DATABASE " + databaseName() + " FROM " + readerRole);
            st.execute("DROP ROLE IF EXISTS " + readerRole);
        }
    }

    private String databaseName() {
        String url = config.jdbcUrl();
        String tail = url.substring(url.lastIndexOf('/') + 1);
        int q = tail.indexOf('?');
        return q >= 0 ? tail.substring(0, q) : tail;
    }

    private static void exec(Connection c, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            ps.executeUpdate();
        }
    }

    private long queryLong(String sql, Object param) throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next(), "expected a row for " + sql);
                return rs.getLong(1);
            }
        }
    }

    private boolean exists(String sql, Object param) throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }
}
