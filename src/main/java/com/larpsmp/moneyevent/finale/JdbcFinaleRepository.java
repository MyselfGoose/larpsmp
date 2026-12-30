package com.larpsmp.moneyevent.finale;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;

/**
 * JDBC persistence for finale sessions, participants, body snapshots, and the runtime singleton.
 */
public final class JdbcFinaleRepository {

    private final DataSource dataSource;

    public JdbcFinaleRepository(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    }

    public void upsertSession(FinaleSession session) throws SQLException {
        String sql = """
                INSERT INTO finale_sessions (
                    session_id, phase, stage, paused, intermission_deadline,
                    intermission_remaining_millis, created_at, updated_at, ended_at,
                    capture_point_index, capture_owner, capture_progress_millis,
                    capture_thresholds, capture_pending,
                    egg_index, egg_state, egg_carrier, egg_carry_deadline,
                    egg_delivered_count, egg_reward_pending
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (session_id) DO UPDATE SET
                    phase = EXCLUDED.phase,
                    stage = EXCLUDED.stage,
                    paused = EXCLUDED.paused,
                    intermission_deadline = EXCLUDED.intermission_deadline,
                    intermission_remaining_millis = EXCLUDED.intermission_remaining_millis,
                    updated_at = EXCLUDED.updated_at,
                    ended_at = EXCLUDED.ended_at,
                    capture_point_index = EXCLUDED.capture_point_index,
                    capture_owner = EXCLUDED.capture_owner,
                    capture_progress_millis = EXCLUDED.capture_progress_millis,
                    capture_thresholds = EXCLUDED.capture_thresholds,
                    capture_pending = EXCLUDED.capture_pending,
                    egg_index = EXCLUDED.egg_index,
                    egg_state = EXCLUDED.egg_state,
                    egg_carrier = EXCLUDED.egg_carrier,
                    egg_carry_deadline = EXCLUDED.egg_carry_deadline,
                    egg_delivered_count = EXCLUDED.egg_delivered_count,
                    egg_reward_pending = EXCLUDED.egg_reward_pending
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, session.sessionId());
            statement.setString(2, session.phase().name());
            statement.setInt(3, session.stage());
            statement.setBoolean(4, session.paused());
            if (session.intermissionDeadline() == null) {
                statement.setNull(5, Types.TIMESTAMP);
            } else {
                statement.setTimestamp(5, Timestamp.from(session.intermissionDeadline()));
            }
            if (session.intermissionRemainingMillis() == null) {
                statement.setNull(6, Types.BIGINT);
            } else {
                statement.setLong(6, session.intermissionRemainingMillis());
            }
            statement.setTimestamp(7, Timestamp.from(session.createdAt()));
            statement.setTimestamp(8, Timestamp.from(session.updatedAt()));
            if (session.endedAt() == null) {
                statement.setNull(9, Types.TIMESTAMP);
            } else {
                statement.setTimestamp(9, Timestamp.from(session.endedAt()));
            }
            statement.setInt(10, session.capturePointIndex());
            if (session.captureOwner() == null) {
                statement.setNull(11, Types.OTHER);
            } else {
                statement.setObject(11, session.captureOwner());
            }
            statement.setLong(12, session.captureProgressMillis());
            statement.setString(13, session.captureThresholds());
            statement.setBoolean(14, session.capturePending());
            statement.setInt(15, session.eggIndex());
            statement.setString(16, session.eggState().name());
            if (session.eggCarrier() == null) {
                statement.setNull(17, Types.OTHER);
            } else {
                statement.setObject(17, session.eggCarrier());
            }
            if (session.eggCarryDeadline() == null) {
                statement.setNull(18, Types.TIMESTAMP);
            } else {
                statement.setTimestamp(18, Timestamp.from(session.eggCarryDeadline()));
            }
            statement.setInt(19, session.eggDeliveredCount());
            statement.setBoolean(20, session.eggRewardPending());
            statement.executeUpdate();
        }
    }

    public void upsertParticipant(UUID sessionId, UUID accountId, FinaleParticipantState state)
            throws SQLException {
        String sql = """
                INSERT INTO finale_participants (session_id, account_id, state)
                VALUES (?, ?, ?)
                ON CONFLICT (session_id, account_id) DO UPDATE SET state = EXCLUDED.state
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, sessionId);
            statement.setObject(2, accountId);
            statement.setString(3, state.name());
            statement.executeUpdate();
        }
    }

    /** Records the participant's current life id (minted on entry and on each respawn, FN-B). */
    public void updateParticipantLife(UUID sessionId, UUID accountId, UUID lifeId) throws SQLException {
        String sql = "UPDATE finale_participants SET current_life_id = ? "
                + "WHERE session_id = ? AND account_id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            if (lifeId == null) {
                statement.setNull(1, Types.OTHER);
            } else {
                statement.setObject(1, lifeId);
            }
            statement.setObject(2, sessionId);
            statement.setObject(3, accountId);
            statement.executeUpdate();
        }
    }

    public void upsertKit(FinaleKit kit) throws SQLException {
        String sql = """
                INSERT INTO finale_kits (kit_id, inventory_data, armor_data, offhand_data, updated_at)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (kit_id) DO UPDATE SET
                    inventory_data = EXCLUDED.inventory_data,
                    armor_data = EXCLUDED.armor_data,
                    offhand_data = EXCLUDED.offhand_data,
                    updated_at = EXCLUDED.updated_at
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, FinaleRules.KIT_ID);
            statement.setBytes(2, kit.inventoryData());
            statement.setBytes(3, kit.armorData());
            statement.setBytes(4, kit.offhandData());
            statement.setTimestamp(5, Timestamp.from(kit.updatedAt()));
            statement.executeUpdate();
        }
    }

    public Optional<FinaleKit> findKit() throws SQLException {
        String sql = "SELECT inventory_data, armor_data, offhand_data, updated_at "
                + "FROM finale_kits WHERE kit_id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, FinaleRules.KIT_ID);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                return Optional.of(new FinaleKit(
                        resultSet.getBytes("inventory_data"),
                        resultSet.getBytes("armor_data"),
                        resultSet.getBytes("offhand_data"),
                        resultSet.getTimestamp("updated_at").toInstant()));
            }
        }
    }

    public void upsertBodySnapshot(UUID sessionId, FinaleBodySnapshot snapshot) throws SQLException {
        String sql = """
                INSERT INTO finale_body_snapshots (
                    session_id, account_id, world_name, x, y, z, yaw, pitch,
                    inventory_data, armor_data, offhand_data, ender_chest_data,
                    health, food_level, saturation, exhaustion, level, total_experience, exp,
                    game_mode, potion_effects_data
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (session_id, account_id) DO UPDATE SET
                    world_name = EXCLUDED.world_name,
                    x = EXCLUDED.x,
                    y = EXCLUDED.y,
                    z = EXCLUDED.z,
                    yaw = EXCLUDED.yaw,
                    pitch = EXCLUDED.pitch,
                    inventory_data = EXCLUDED.inventory_data,
                    armor_data = EXCLUDED.armor_data,
                    offhand_data = EXCLUDED.offhand_data,
                    ender_chest_data = EXCLUDED.ender_chest_data,
                    health = EXCLUDED.health,
                    food_level = EXCLUDED.food_level,
                    saturation = EXCLUDED.saturation,
                    exhaustion = EXCLUDED.exhaustion,
                    level = EXCLUDED.level,
                    total_experience = EXCLUDED.total_experience,
                    exp = EXCLUDED.exp,
                    game_mode = EXCLUDED.game_mode,
                    potion_effects_data = EXCLUDED.potion_effects_data
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, sessionId);
            statement.setObject(2, snapshot.accountId());
            statement.setString(3, snapshot.worldName());
            statement.setDouble(4, snapshot.x());
            statement.setDouble(5, snapshot.y());
            statement.setDouble(6, snapshot.z());
            statement.setFloat(7, snapshot.yaw());
            statement.setFloat(8, snapshot.pitch());
            statement.setBytes(9, snapshot.inventoryData());
            statement.setBytes(10, snapshot.armorData());
            statement.setBytes(11, snapshot.offhandData());
            statement.setBytes(12, snapshot.enderChestData());
            statement.setDouble(13, snapshot.health());
            statement.setInt(14, snapshot.foodLevel());
            statement.setFloat(15, snapshot.saturation());
            statement.setFloat(16, snapshot.exhaustion());
            statement.setInt(17, snapshot.level());
            statement.setInt(18, snapshot.totalExperience());
            statement.setFloat(19, snapshot.exp());
            statement.setString(20, snapshot.gameMode());
            statement.setBytes(21, snapshot.potionEffectsData());
            statement.executeUpdate();
        }
    }

    public void setRuntime(UUID sessionId, Instant now) throws SQLException {
        String sql = """
                INSERT INTO finale_runtime (singleton_key, active_session_id, updated_at)
                VALUES ('default', ?, ?)
                ON CONFLICT (singleton_key) DO UPDATE SET
                    active_session_id = EXCLUDED.active_session_id,
                    updated_at = EXCLUDED.updated_at
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            if (sessionId == null) {
                statement.setNull(1, Types.OTHER);
            } else {
                statement.setObject(1, sessionId);
            }
            statement.setTimestamp(2, Timestamp.from(now));
            statement.executeUpdate();
        }
    }

    /**
     * Publishes the capture percent denominator (the boss bar's reference) so the website's
     * {@code public_finale_live.capture_percent} matches the in-game bar exactly.
     */
    public void setCaptureReferenceMillis(long referenceMillis) throws SQLException {
        String sql = """
                UPDATE finale_runtime SET capture_reference_millis = ?
                WHERE singleton_key = 'default'
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, Math.max(1L, referenceMillis));
            statement.executeUpdate();
        }
    }

    public Optional<UUID> loadActiveSessionId() throws SQLException {
        String sql = "SELECT active_session_id FROM finale_runtime WHERE singleton_key = 'default'";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                return Optional.empty();
            }
            Object value = resultSet.getObject("active_session_id");
            if (value == null) {
                return Optional.empty();
            }
            return Optional.of((UUID) value);
        }
    }

    public Optional<FinaleSession> findSession(UUID sessionId) throws SQLException {
        String sql = """
                SELECT session_id, phase, stage, paused, intermission_deadline,
                       intermission_remaining_millis, created_at, updated_at, ended_at,
                       capture_point_index, capture_owner, capture_progress_millis,
                       capture_thresholds, capture_pending,
                       egg_index, egg_state, egg_carrier, egg_carry_deadline,
                       egg_delivered_count, egg_reward_pending
                FROM finale_sessions WHERE session_id = ?
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, sessionId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                FinaleSession session = mapSession(resultSet);
                session.loadParticipants(loadParticipants(sessionId));
                session.loadCurrentLives(loadCurrentLives(sessionId));
                session.loadBodySnapshots(loadBodySnapshots(sessionId));
                return Optional.of(session);
            }
        }
    }

    private Map<UUID, FinaleParticipantState> loadParticipants(UUID sessionId) throws SQLException {
        String sql = "SELECT account_id, state FROM finale_participants WHERE session_id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, sessionId);
            try (ResultSet resultSet = statement.executeQuery()) {
                Map<UUID, FinaleParticipantState> participants = new LinkedHashMap<>();
                while (resultSet.next()) {
                    UUID accountId = (UUID) resultSet.getObject("account_id");
                    participants.put(accountId, parseState(resultSet.getString("state")));
                }
                return participants;
            }
        }
    }

    private Map<UUID, UUID> loadCurrentLives(UUID sessionId) throws SQLException {
        String sql = "SELECT account_id, current_life_id FROM finale_participants "
                + "WHERE session_id = ? AND current_life_id IS NOT NULL";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, sessionId);
            try (ResultSet resultSet = statement.executeQuery()) {
                Map<UUID, UUID> lives = new LinkedHashMap<>();
                while (resultSet.next()) {
                    lives.put((UUID) resultSet.getObject("account_id"),
                            (UUID) resultSet.getObject("current_life_id"));
                }
                return lives;
            }
        }
    }

    private Map<UUID, FinaleBodySnapshot> loadBodySnapshots(UUID sessionId) throws SQLException {
        String sql = """
                SELECT account_id, world_name, x, y, z, yaw, pitch,
                       inventory_data, armor_data, offhand_data, ender_chest_data,
                       health, food_level, saturation, exhaustion, level, total_experience, exp,
                       game_mode, potion_effects_data
                FROM finale_body_snapshots
                WHERE session_id = ?
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, sessionId);
            try (ResultSet resultSet = statement.executeQuery()) {
                Map<UUID, FinaleBodySnapshot> snapshots = new LinkedHashMap<>();
                while (resultSet.next()) {
                    UUID accountId = (UUID) resultSet.getObject("account_id");
                    snapshots.put(accountId, new FinaleBodySnapshot(
                            accountId,
                            resultSet.getString("world_name"),
                            resultSet.getDouble("x"),
                            resultSet.getDouble("y"),
                            resultSet.getDouble("z"),
                            resultSet.getFloat("yaw"),
                            resultSet.getFloat("pitch"),
                            resultSet.getBytes("inventory_data"),
                            resultSet.getBytes("armor_data"),
                            resultSet.getBytes("offhand_data"),
                            resultSet.getBytes("ender_chest_data"),
                            resultSet.getDouble("health"),
                            resultSet.getInt("food_level"),
                            resultSet.getFloat("saturation"),
                            resultSet.getFloat("exhaustion"),
                            resultSet.getInt("level"),
                            resultSet.getInt("total_experience"),
                            resultSet.getFloat("exp"),
                            resultSet.getString("game_mode"),
                            resultSet.getBytes("potion_effects_data")
                    ));
                }
                return snapshots;
            }
        }
    }

    private static FinaleSession mapSession(ResultSet resultSet) throws SQLException {
        Timestamp deadline = resultSet.getTimestamp("intermission_deadline");
        long remaining = resultSet.getLong("intermission_remaining_millis");
        boolean remainingNull = resultSet.wasNull();
        Timestamp ended = resultSet.getTimestamp("ended_at");
        FinaleSession session = new FinaleSession(
                (UUID) resultSet.getObject("session_id"),
                FinalePhase.valueOf(resultSet.getString("phase")),
                resultSet.getInt("stage"),
                resultSet.getBoolean("paused"),
                deadline == null ? null : deadline.toInstant(),
                remainingNull ? null : remaining,
                resultSet.getTimestamp("created_at").toInstant(),
                resultSet.getTimestamp("updated_at").toInstant(),
                ended == null ? null : ended.toInstant()
        );
        session.loadCaptureState(
                resultSet.getInt("capture_point_index"),
                (UUID) resultSet.getObject("capture_owner"),
                resultSet.getLong("capture_progress_millis"),
                resultSet.getString("capture_thresholds"),
                resultSet.getBoolean("capture_pending"));
        Timestamp eggDeadline = resultSet.getTimestamp("egg_carry_deadline");
        session.loadEggState(
                resultSet.getInt("egg_index"),
                parseEggState(resultSet.getString("egg_state")),
                (UUID) resultSet.getObject("egg_carrier"),
                eggDeadline == null ? null : eggDeadline.toInstant(),
                resultSet.getInt("egg_delivered_count"),
                resultSet.getBoolean("egg_reward_pending"));
        return session;
    }

    private static FinaleParticipantState parseState(String value) {
        try {
            return FinaleParticipantState.valueOf(value);
        } catch (IllegalArgumentException exception) {
            return FinaleParticipantState.ACTIVE;
        }
    }

    private static FinaleEggState parseEggState(String value) {
        if (value == null) {
            return FinaleEggState.NONE;
        }
        try {
            return FinaleEggState.valueOf(value);
        } catch (IllegalArgumentException exception) {
            return FinaleEggState.NONE;
        }
    }
}
