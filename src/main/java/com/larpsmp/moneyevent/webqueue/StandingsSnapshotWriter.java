package com.larpsmp.moneyevent.webqueue;

import com.larpsmp.moneyevent.team.Team;
import com.larpsmp.moneyevent.team.TeamService;
import com.larpsmp.moneyevent.wallet.MoneyService;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sql.DataSource;

public final class StandingsSnapshotWriter implements Runnable {

    private final TeamService teams;
    private final MoneyService money;
    private final DataSource dataSource;
    private final Logger logger;

    public StandingsSnapshotWriter(TeamService teams, MoneyService money,
                                   DataSource dataSource, Logger logger) {
        this.teams = teams;
        this.money = money;
        this.dataSource = dataSource;
        this.logger = logger;
    }

    public void takeSnapshot(String cause) {
        try {
            List<Team> allTeams = teams.listTeams();
            try (Connection conn = dataSource.getConnection()) {
                conn.setAutoCommit(false);
                try (PreparedStatement stmt = conn.prepareStatement(
                        "INSERT INTO standings_snapshots (team_id, wealth, cause) VALUES (?, ?, ?)")) {
                    for (Team team : allTeams) {
                        long wealth = money.teamWealth(team.id());
                        stmt.setObject(1, team.id());
                        stmt.setLong(2, wealth);
                        stmt.setString(3, cause);
                        stmt.addBatch();
                    }
                    stmt.executeBatch();
                }
                conn.commit();
            }
        } catch (Exception e) {
            logger.log(Level.WARNING, "Standings snapshot failed", e);
        }
    }

    @Override
    public void run() {
        takeSnapshot("periodic");
    }
}
