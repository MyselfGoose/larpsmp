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
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.jetbrains.annotations.Nullable;

/**
 * Competition clock: schedule, timezone, final cutoff (money freeze) and results.
 *
 * <p>The freeze is time-based: once {@code now ≥ final_cutoff_at} the plugin freezes money and
 * records results version 1 once. Results are published by an operator. All methods use plain JDBC
 * and must run off the main thread.
 */
public final class CompetitionService {

    private final MoneyService money;
    private final TeamService teams;
    private final DataSource dataSource;
    private final Logger logger;
    /** True once the freeze (and results v1) is stored; a frozen-in-memory bank with this false is retried. */
    private volatile boolean freezePersisted;
    private volatile java.time.ZoneId zone = java.time.ZoneId.of("Europe/London");
    private volatile java.util.function.Consumer<java.time.ZoneId> zoneListener = ignored -> { };

    public CompetitionService(MoneyService money, TeamService teams, DataSource dataSource, Logger logger) {
        this.money = money;
        this.teams = teams;
        this.dataSource = dataSource;
        this.logger = logger;
    }

    private void ensureStateRow(Connection conn) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(
                "INSERT INTO competition_state (id) VALUES (1) ON CONFLICT (id) DO NOTHING")) {
            stmt.executeUpdate();
        }
    }

    public void restoreFromDatabase() {
        try (Connection conn = dataSource.getConnection()) {
            ensureStateRow(conn);
            try (PreparedStatement stmt = conn.prepareStatement(
                    "SELECT frozen_at, final_cutoff_at, timezone FROM competition_state WHERE id = 1");
                 ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    applyZone(rs.getString("timezone"));
                    Timestamp cutoff = rs.getTimestamp("final_cutoff_at");
                    money.setFinalCutoff(cutoff == null ? null : cutoff.toInstant());
                    Timestamp frozenAt = rs.getTimestamp("frozen_at");
                    if (frozenAt != null) {
                        freezePersisted = true;
                        money.setFrozen(true);
                        logger.info("Competition frozen since " + frozenAt.toInstant());
                    }
                }
            }
        } catch (SQLException e) {
            logger.log(Level.WARNING, "Failed to read competition state", e);
        }
        checkCutoff();
    }

    /** The event time zone (competition days, schedules). */
    public java.time.ZoneId zone() {
        return zone;
    }

    /** Called with the current zone now and on every change; used so capture days follow the event zone. */
    public void onZoneChange(java.util.function.Consumer<java.time.ZoneId> listener) {
        this.zoneListener = listener;
        listener.accept(zone);
    }

    public boolean isFreezePersisted() {
        return freezePersisted;
    }

    public void checkCutoff() {
        if (money.isFrozen()) {
            if (!freezePersisted) {
                freeze("retrying to save the freeze", null); // frozen in memory, database write failed before
            }
            return;
        }
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "SELECT final_cutoff_at, now() FROM competition_state WHERE id = 1");
             ResultSet rs = stmt.executeQuery()) {
            if (rs.next()) {
                Timestamp cutoff = rs.getTimestamp(1);
                if (cutoff != null && !rs.getTimestamp(2).toInstant().isBefore(cutoff.toInstant())) {
                    freeze("final cutoff reached", null);
                }
            }
        } catch (SQLException e) {
            logger.log(Level.WARNING, "Cutoff check failed", e);
        }
    }

    /**
     * Freeze money and record results v1. The results snapshot is taken while holding the
     * MoneyService lock, so it contains exactly the commits before the freeze.
     */
    public boolean freeze(String reason, @Nullable UUID actorAccountId) {
        synchronized (money) {
            if (money.isFrozen() && freezePersisted) {
                return true;
            }
            money.setFrozen(true);
            try (Connection conn = dataSource.getConnection()) {
                conn.setAutoCommit(false);
                try {
                    ensureStateRow(conn);
                    try (PreparedStatement stmt = conn.prepareStatement(
                            "UPDATE competition_state SET frozen_at = now(), "
                                    + "final_cutoff_at = COALESCE(final_cutoff_at, now()), updated_at = now() WHERE id = 1")) {
                        stmt.executeUpdate();
                    }
                    recordResults(conn, reason, actorAccountId);
                    conn.commit();
                    freezePersisted = true;
                } catch (SQLException exception) {
                    conn.rollback();
                    throw exception;
                }
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to persist freeze (money stays frozen in memory; will retry)", e);
                return false;
            }
        }
        logger.info("Competition frozen: " + reason);
        return true;
    }

    private void recordResults(Connection conn, String reason, @Nullable UUID actor) throws SQLException {
        int existing;
        try (PreparedStatement stmt = conn.prepareStatement("SELECT count(*) FROM competition_results");
             ResultSet rs = stmt.executeQuery()) {
            rs.next();
            existing = rs.getInt(1);
        }
        if (existing > 0) {
            return; // v1 is written once; corrections create later versions.
        }
        List<Team> allTeams = teams.listTeams();
        record TeamWealth(Team team, long wealth) {
        }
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
                "INSERT INTO competition_results (version, team_id, rank, wealth, tied, reason, recorded_by) "
                        + "VALUES (1, ?, ?, ?, ?, ?, ?)")) {
            int rank = 0;
            long previous = Long.MIN_VALUE;
            for (int i = 0; i < ranked.size(); i++) {
                long wealth = ranked.get(i).wealth;
                if (wealth != previous) {
                    rank = i + 1;
                }
                boolean tied = (i > 0 && wealth == ranked.get(i - 1).wealth)
                        || (i + 1 < ranked.size() && wealth == ranked.get(i + 1).wealth);
                stmt.setObject(1, ranked.get(i).team.id());
                stmt.setInt(2, rank);
                stmt.setLong(3, wealth);
                stmt.setBoolean(4, tied);
                stmt.setString(5, reason);
                stmt.setObject(6, actor);
                stmt.addBatch();
                previous = wealth;
            }
            stmt.executeBatch();
        }
    }

    public UUID upsertSchedule(@Nullable UUID id, String kind, String label, Instant startsAt,
                               @Nullable Instant endsAt, @Nullable String notes) throws SQLException {
        if (endsAt != null && endsAt.isBefore(startsAt)) {
            throw new IllegalArgumentException("End time is before start time.");
        }
        try (Connection conn = dataSource.getConnection()) {
            if (id != null) {
                try (PreparedStatement stmt = conn.prepareStatement(
                        "UPDATE competition_schedule SET kind = ?, label = ?, starts_at = ?, ends_at = ?, notes = ?, "
                                + "updated_at = now() WHERE id = ?")) {
                    stmt.setString(1, kind);
                    stmt.setString(2, label);
                    stmt.setTimestamp(3, Timestamp.from(startsAt));
                    stmt.setTimestamp(4, endsAt == null ? null : Timestamp.from(endsAt));
                    stmt.setString(5, notes == null ? "" : notes);
                    stmt.setObject(6, id);
                    if (stmt.executeUpdate() == 0) {
                        throw new IllegalArgumentException("That schedule entry no longer exists.");
                    }
                    return id;
                }
            }
            try (PreparedStatement stmt = conn.prepareStatement(
                    "INSERT INTO competition_schedule (kind, label, starts_at, ends_at, notes) VALUES (?, ?, ?, ?, ?) RETURNING id")) {
                stmt.setString(1, kind);
                stmt.setString(2, label);
                stmt.setTimestamp(3, Timestamp.from(startsAt));
                stmt.setTimestamp(4, endsAt == null ? null : Timestamp.from(endsAt));
                stmt.setString(5, notes == null ? "" : notes);
                try (ResultSet rs = stmt.executeQuery()) {
                    rs.next();
                    return rs.getObject(1, UUID.class);
                }
            }
        }
    }

    public boolean deleteSchedule(UUID id) throws SQLException {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement("DELETE FROM competition_schedule WHERE id = ?")) {
            stmt.setObject(1, id);
            return stmt.executeUpdate() > 0;
        }
    }

    public void setTimezone(String zoneId) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            ensureStateRow(conn);
            try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE competition_state SET timezone = ?, updated_at = now() WHERE id = 1")) {
                stmt.setString(1, zoneId);
                stmt.executeUpdate();
            }
        }
        applyZone(zoneId);
    }

    private void applyZone(@Nullable String zoneId) {
        if (zoneId == null) {
            return;
        }
        try {
            java.time.ZoneId parsed = java.time.ZoneId.of(zoneId);
            this.zone = parsed;
            zoneListener.accept(parsed);
        } catch (java.time.DateTimeException exception) {
            logger.warning("Ignoring invalid competition time zone '" + zoneId + "'");
        }
    }

    /** Set or clear the fixed cutoff. Refused once frozen. */
    public void setCutoff(@Nullable Instant at) throws SQLException {
        if (money.isFrozen()) {
            throw new IllegalStateException("The competition is already frozen; the cutoff can no longer change.");
        }
        try (Connection conn = dataSource.getConnection()) {
            ensureStateRow(conn);
            try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE competition_state SET final_cutoff_at = ?, updated_at = now() WHERE id = 1")) {
                stmt.setTimestamp(1, at == null ? null : Timestamp.from(at));
                stmt.executeUpdate();
            }
        }
        money.setFinalCutoff(at);
        checkCutoff();
    }

    /** Publish the latest results version. Requires the freeze to have happened. */
    public int publishResults(boolean revealHidden) throws SQLException {
        if (!money.isFrozen()) {
            throw new IllegalStateException("Results are recorded at the final cutoff. Declare the cutoff first.");
        }
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int version;
                try (PreparedStatement stmt = conn.prepareStatement("SELECT COALESCE(max(version), 0) FROM competition_results");
                     ResultSet rs = stmt.executeQuery()) {
                    rs.next();
                    version = rs.getInt(1);
                }
                if (version == 0) {
                    throw new IllegalStateException("No results were recorded at the cutoff.");
                }
                try (PreparedStatement stmt = conn.prepareStatement(
                        "UPDATE competition_results SET reveal_hidden = ? WHERE version = ?")) {
                    stmt.setBoolean(1, revealHidden);
                    stmt.setInt(2, version);
                    stmt.executeUpdate();
                }
                try (PreparedStatement stmt = conn.prepareStatement(
                        "UPDATE competition_state SET results_published_at = now(), updated_at = now() WHERE id = 1")) {
                    stmt.executeUpdate();
                }
                conn.commit();
                return version;
            } catch (SQLException | RuntimeException exception) {
                conn.rollback();
                throw exception;
            }
        }
    }
}
