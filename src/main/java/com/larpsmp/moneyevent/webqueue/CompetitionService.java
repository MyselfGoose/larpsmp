package com.larpsmp.moneyevent.webqueue;

import com.larpsmp.moneyevent.team.Team;
import com.larpsmp.moneyevent.team.TeamService;
import com.larpsmp.moneyevent.wallet.MoneyService;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sql.DataSource;

public final class CompetitionService {

    private final MoneyService money;
    private final TeamService teams;
    private final DataSource dataSource;
    private final Logger logger;

    public CompetitionService(MoneyService money, TeamService teams,
                              DataSource dataSource, Logger logger) {
        this.money = money;
        this.teams = teams;
        this.dataSource = dataSource;
        this.logger = logger;
    }

    public void restoreFromDatabase() {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "SELECT frozen_at FROM competition_state WHERE id = 1")) {
            ResultSet rs = stmt.executeQuery();
            if (rs.next()) {
                Timestamp frozenAt = rs.getTimestamp("frozen_at");
                if (frozenAt != null) {
                    money.setFrozen(true);
                    logger.info("Competition frozen since " + frozenAt.toInstant());
                }
            }
        } catch (SQLException e) {
            logger.log(Level.WARNING, "Failed to read competition state", e);
        }
    }

    public void checkCutoff() {
        if (money.isFrozen()) return;
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "SELECT final_cutoff_at FROM competition_state WHERE id = 1")) {
            ResultSet rs = stmt.executeQuery();
            if (rs.next()) {
                Timestamp cutoff = rs.getTimestamp("final_cutoff_at");
                if (cutoff != null && Instant.now().isAfter(cutoff.toInstant())) {
                    freeze("auto_cutoff");
                }
            }
        } catch (SQLException e) {
            logger.log(Level.WARNING, "Cutoff check failed", e);
        }
    }

    public synchronized void freeze(String reason) {
        if (money.isFrozen()) return;
        money.setFrozen(true);
        Instant now = Instant.now();
        try (Connection conn = dataSource.getConnection()) {
            try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE competition_state SET frozen_at = ?, updated_at = ? WHERE id = 1")) {
                stmt.setTimestamp(1, Timestamp.from(now));
                stmt.setTimestamp(2, Timestamp.from(now));
                stmt.executeUpdate();
            }
            recordResults(conn);
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Failed to persist freeze", e);
        }
        logger.info("Competition frozen: " + reason);
    }

    private void recordResults(Connection conn) throws SQLException {
        int version = nextResultsVersion(conn);
        List<Team> allTeams = teams.listTeams();

        record TeamWealth(Team team, long wealth) {}
        List<TeamWealth> ranked = allTeams.stream()
                .map(t -> {
                    try {
                        return new TeamWealth(t, money.teamWealth(t.id()));
                    } catch (Exception e) {
                        return new TeamWealth(t, 0L);
                    }
                })
                .sorted((a, b) -> Long.compare(b.wealth, a.wealth))
                .toList();

        try (PreparedStatement stmt = conn.prepareStatement(
                "INSERT INTO competition_results (version, team_id, rank, wealth, tied, reason) " +
                "VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING")) {
            int rank = 1;
            for (int i = 0; i < ranked.size(); i++) {
                boolean tied = i > 0 && ranked.get(i).wealth == ranked.get(i - 1).wealth;
                stmt.setInt(1, version);
                stmt.setObject(2, ranked.get(i).team.id());
                stmt.setInt(3, tied ? rank : i + 1);
                stmt.setLong(4, ranked.get(i).wealth);
                stmt.setBoolean(5, tied);
                stmt.setString(6, "auto_freeze");
                stmt.addBatch();
                if (!tied) rank = i + 1;
            }
            stmt.executeBatch();
        }
    }

    private int nextResultsVersion(Connection conn) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(
                "SELECT COALESCE(MAX(version), 0) + 1 AS v FROM competition_results")) {
            ResultSet rs = stmt.executeQuery();
            rs.next();
            return rs.getInt("v");
        }
    }
}
