package com.larpsmp.moneyevent.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
    private final List<UUID> transactionIds = new ArrayList<>();
    private final List<UUID> auctionSessionIds = new ArrayList<>();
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
            // Children first: parent_transaction_id is a FK.
            for (int i = transactionIds.size() - 1; i >= 0; i--) {
                exec(c, "DELETE FROM wallet_transactions WHERE id = ?", transactionIds.get(i));
            }
            for (UUID sessionId : auctionSessionIds) {
                exec(c, "DELETE FROM auction_sessions WHERE session_id = ?", sessionId);
            }
            for (UUID accountId : accountIds) {
                exec(c, "DELETE FROM hidden_balance_accounts WHERE account_id = ?", accountId);
            }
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
                    assertFalse(def.contains("code_hash"), name + " must not reference code_hash");
                    assertFalse(def.contains(".reason"), name + " must not expose ledger/admin reasons");
                    assertFalse(def.contains(".command"), name + " must not expose ledger commands");
                    assertFalse(def.contains("actor_"), name + " must not expose actors");
                    assertFalse(def.contains("balance_before") || def.contains("balance_after"),
                            name + " must not expose before/after balances");
                }
                // V019/V020/V025 views plus V026 public_competitors.
                assertTrue(count >= 11, "expected the WEB-E public views to exist (found " + count + ")");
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

    // ---- V026 privacy ------------------------------------------------------------------------

    @Test
    void hiddenPlayerLeavesPlayerStandingsAndRanksAreRecomputed() throws Exception {
        long rankBBefore = queryLong("SELECT rank FROM public_player_standings WHERE account_id = ?", accountB);
        try (Connection c = dataSource.getConnection()) {
            exec(c, "INSERT INTO hidden_balance_accounts (account_id) VALUES (?)", accountA);
        }
        assertFalse(exists("SELECT 1 FROM public_player_standings WHERE account_id = ?", accountA),
                "a hidden player's balance must not be public");
        long rankBAfter = queryLong("SELECT rank FROM public_player_standings WHERE account_id = ?", accountB);
        assertEquals(rankBBefore - 1, rankBAfter, "ranks are recomputed among visible players only");

        // Still listed as a competitor, flagged hidden; team wealth (the score) is unchanged.
        assertFalse(queryBoolean("SELECT balance_visible FROM public_competitors WHERE account_id = ?", accountA));
        assertTrue(queryBoolean("SELECT balance_visible FROM public_competitors WHERE account_id = ?", accountB));
        assertEquals(800L, queryLong("SELECT wealth FROM public_team_standings WHERE team_id = ?", teamId));
    }

    @Test
    void hiddenTeamTotalsMaskWealthAndHistoryOnTheWebLikeInGame() throws Exception {
        boolean previous = queryBoolean(
                "SELECT team_totals_visible FROM economy_settings WHERE id = ?", (short) 1);
        try (Connection c = dataSource.getConnection()) {
            exec(c, "INSERT INTO standings_snapshots (team_id, wealth) VALUES (?, 800)", teamId);
            exec(c, "UPDATE economy_settings SET team_totals_visible = FALSE WHERE id = 1");
        }
        try {
            assertTrue(exists("SELECT 1 FROM public_team_standings WHERE team_id = ?", teamId),
                    "the team itself stays listed");
            assertNull(queryObject("SELECT wealth FROM public_team_standings WHERE team_id = ?", teamId));
            assertNull(queryObject("SELECT rank FROM public_team_standings WHERE team_id = ?", teamId));
            assertNull(queryObject("SELECT gap_to_leader FROM public_team_standings WHERE team_id = ?", teamId));
            assertFalse(exists("SELECT 1 FROM public_wealth_history WHERE team_id = ?", teamId));
        } finally {
            try (Connection c = dataSource.getConnection()) {
                exec(c, "UPDATE economy_settings SET team_totals_visible = ? WHERE id = 1", previous);
                exec(c, "DELETE FROM standings_snapshots WHERE team_id = ?", teamId);
            }
        }
        assertEquals(800L, queryLong("SELECT wealth FROM public_team_standings WHERE team_id = ?", teamId));
    }

    @Test
    void liveViewNeverExposesOperatorIntel() throws Exception {
        String def = queryString("SELECT pg_get_viewdef(?::regclass)", "public.public_live");
        assertFalse(def.contains("intel"), "public_live must only read runtime->'public'");
        assertFalse(def.contains("supported_commands") || def.contains("warnings") || def.contains("instance_id"));
    }

    @Test
    void globalVisibilityOffHidesEveryIndividualBalance() throws Exception {
        boolean previous = queryBoolean(
                "SELECT player_balances_visible FROM economy_settings WHERE id = ?", (short) 1);
        try (Connection c = dataSource.getConnection()) {
            exec(c, "UPDATE economy_settings SET player_balances_visible = FALSE WHERE id = 1");
        }
        try {
            assertFalse(exists("SELECT 1 FROM public_player_standings WHERE account_id = ?", accountA));
            assertFalse(exists("SELECT 1 FROM public_player_standings WHERE account_id = ?", accountB));
            assertFalse(queryBoolean(
                    "SELECT balance_visible FROM public_competitors WHERE account_id = ?", accountB));
            assertEquals(800L, queryLong("SELECT wealth FROM public_team_standings WHERE team_id = ?", teamId));
        } finally {
            try (Connection c = dataSource.getConnection()) {
                exec(c, "UPDATE economy_settings SET player_balances_visible = ? WHERE id = 1", previous);
            }
        }
    }

    @Test
    void activityListsOneRowPerEventAndMasksBalanceRevealingAmounts() throws Exception {
        UUID killParent = UUID.randomUUID();
        UUID coverChild = UUID.randomUUID();
        UUID transfer = UUID.randomUUID();
        try (Connection c = dataSource.getConnection()) {
            insertTransaction(c, killParent, "DEATH_PAYMENT", 30L, null, accountA, null, "DEATH", deathIds.get(0));
            // A contributor row (the victim's partial payment) reveals a balance: never public.
            insertTransaction(c, coverChild, "DEATH_PAYMENT", 12L, accountB, null, killParent, "DEATH",
                    deathIds.get(0));
            insertTransaction(c, transfer, "TRANSFER", 40L, accountB, accountA, null, "", "");
        }

        assertTrue(exists("SELECT 1 FROM public_recent_activity WHERE transaction_id = ?", killParent));
        assertFalse(exists("SELECT 1 FROM public_recent_activity WHERE transaction_id = ?", coverChild),
                "child ledger rows must not appear in the public feed");
        assertEquals("rmb_" + suffix, queryString(
                "SELECT victim_username FROM public_recent_activity WHERE transaction_id = ?", killParent));
        assertEquals(40L, queryLong("SELECT amount FROM public_recent_activity WHERE transaction_id = ?", transfer));
        assertFalse(queryBoolean(
                "SELECT amount_masked FROM public_recent_activity WHERE transaction_id = ?", transfer));

        try (Connection c = dataSource.getConnection()) {
            exec(c, "INSERT INTO hidden_balance_accounts (account_id) VALUES (?)", accountB);
        }
        assertNull(queryObject("SELECT amount FROM public_recent_activity WHERE transaction_id = ?", transfer),
                "a transfer touching a hidden player has its amount masked");
        assertTrue(queryBoolean(
                "SELECT amount_masked FROM public_recent_activity WHERE transaction_id = ?", transfer));
        assertEquals(30L, queryLong("SELECT amount FROM public_recent_activity WHERE transaction_id = ?", killParent),
                "kill totals are public by the rules and stay visible");
    }

    @Test
    void archivedTeamsLeaveTeamStandingsAndGapIsToTheLeader() throws Exception {
        assertEquals(0L, queryLong("SELECT MIN(gap_to_leader) FROM public_team_standings WHERE TRUE = ?", true),
                "the leader has no gap");
        long leader = queryLong("SELECT MAX(wealth) FROM public_team_standings WHERE TRUE = ?", true);
        assertEquals(leader - 800L,
                queryLong("SELECT gap_to_leader FROM public_team_standings WHERE team_id = ?", teamId));

        try (Connection c = dataSource.getConnection()) {
            exec(c, "UPDATE teams SET archived_at = NOW() WHERE id = ?", teamId);
        }
        assertFalse(exists("SELECT 1 FROM public_team_standings WHERE team_id = ?", teamId),
                "archived teams are not public standings");
    }

    @Test
    void finaleCapturePercentUsesThePluginReferenceAndFloorsLikeTheBossBar() throws Exception {
        UUID sessionId = UUID.randomUUID();
        Object previousSession;
        Object previousReference;
        try (Connection c = dataSource.getConnection()) {
            previousSession = queryObject(
                    "SELECT active_session_id FROM finale_runtime WHERE singleton_key = ?", "default");
            previousReference = queryObject(
                    "SELECT capture_reference_millis FROM finale_runtime WHERE singleton_key = ?", "default");
            exec(c, "INSERT INTO finale_sessions (session_id, phase, created_at, updated_at, "
                            + "capture_point_index, capture_progress_millis) "
                            + "VALUES (?, 'STAGE_ONE', NOW(), NOW(), 0, 99999)", sessionId);
            exec(c, "UPDATE finale_runtime SET active_session_id = ?, capture_reference_millis = 100000 "
                    + "WHERE singleton_key = 'default'", sessionId);
        }
        try {
            // 99999 / 100000 -> 99 (the boss bar floors; the old view's ROUND over 200000 gave 50).
            assertEquals(99L, queryLong(
                    "SELECT capture_percent FROM public_finale_live WHERE session_id = ?", sessionId));
        } finally {
            try (Connection c = dataSource.getConnection()) {
                exec(c, "UPDATE finale_runtime SET active_session_id = ?, capture_reference_millis = ? "
                        + "WHERE singleton_key = 'default'", previousSession, previousReference);
                exec(c, "DELETE FROM finale_sessions WHERE session_id = ?", sessionId);
            }
        }
    }

    private void insertTransaction(Connection c, UUID id, String type, long amount, UUID source, UUID destination,
            UUID parent, String refKind, String refId) throws SQLException {
        exec(c, "INSERT INTO wallet_transactions (id, type, status, amount, source_account_id, "
                        + "destination_account_id, parent_transaction_id, external_ref_kind, external_ref_id, "
                        + "created_at) VALUES (?, ?, 'SUCCESS', ?, ?, ?, ?, ?, ?, NOW())",
                id, type, amount, source, destination, parent, refKind, refId);
        transactionIds.add(id);
    }

    private Object queryObject(String sql, Object param) throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next(), "expected a row for " + sql);
                return rs.getObject(1);
            }
        }
    }

    @Test
    void auctionViewNamesTheTeamThatActuallyOwesAndHidesUnsoldWinners() throws Exception {
        UUID sessionId = UUID.randomUUID();
        auctionSessionIds.add(sessionId);
        UUID forfeitLot = UUID.randomUUID();
        UUID unsoldLot = UUID.randomUUID();
        UUID openLot = UUID.randomUUID();
        try (Connection c = dataSource.getConnection()) {
            exec(c, "INSERT INTO auction_sessions (session_id, status, started_at, updated_at) "
                    + "VALUES (?, 'OPEN', NOW(), NOW())", sessionId);
            // A was the top bidder but forfeited; the lot was offered to B, who now owes 40.
            exec(c, "INSERT INTO auction_lots (lot_id, session_id, lot_number, theme, starting_bid, status, "
                            + "high_bid, high_bidder_account_id, owed_account_id, owed_amount, opened_at, updated_at) "
                            + "VALUES (?, ?, 1, 'Forfeit', 10, 'AWAITING_PAYMENT', 90, ?, ?, 40, NOW(), NOW())",
                    forfeitLot, sessionId, accountA, accountB);
            exec(c, "INSERT INTO auction_lots (lot_id, session_id, lot_number, theme, starting_bid, status, "
                            + "high_bid, high_bidder_account_id, opened_at, updated_at) "
                            + "VALUES (?, ?, 2, 'Unsold', 10, 'UNSOLD', 55, ?, NOW(), NOW())",
                    unsoldLot, sessionId, accountA);
            exec(c, "INSERT INTO auction_lots (lot_id, session_id, lot_number, theme, starting_bid, status, "
                            + "high_bid, high_bidder_account_id, opened_at, updated_at) "
                            + "VALUES (?, ?, 3, 'Live', 10, 'OPEN', 25, ?, NOW(), NOW())",
                    openLot, sessionId, accountA);
        }
        assertEquals(accountB.toString(), queryString(
                "SELECT winner_account_id::text FROM public_auction_lots WHERE lot_id = ?", forfeitLot));
        assertEquals(teamSlug, queryString(
                "SELECT winner_team_slug FROM public_auction_lots WHERE lot_id = ?", forfeitLot));
        assertNull(queryString("SELECT winner_account_id::text FROM public_auction_lots WHERE lot_id = ?", unsoldLot));
        assertNull(queryString("SELECT winner_username FROM public_auction_lots WHERE lot_id = ?", unsoldLot));
        assertNull(queryString("SELECT high_bid::text FROM public_auction_lots WHERE lot_id = ?", unsoldLot));
        assertEquals(accountA.toString(), queryString(
                "SELECT winner_account_id::text FROM public_auction_lots WHERE lot_id = ?", openLot),
                "an open lot still shows the current leader");
    }

    private boolean queryBoolean(String sql, Object param) throws SQLException {
        Object value = queryObject(sql, param);
        assertNotNull(value, "expected a non-null boolean for " + sql);
        return (Boolean) value;
    }

    private String queryString(String sql, Object param) throws SQLException {
        return (String) queryObject(sql, param);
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
