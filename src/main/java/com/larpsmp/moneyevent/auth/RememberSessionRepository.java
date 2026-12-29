package com.larpsmp.moneyevent.auth;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.jetbrains.annotations.Nullable;

/**
 * Persistence for remember-me sessions ({@code auth_remember_sessions}).
 *
 * <p>All writes are parameterized. {@link #recordSession} runs as a single transaction so an
 * account never has two active rows for different profiles, and a Minecraft UUID never has two
 * active rows, honoring the partial unique indexes from {@code V018}.
 */
public final class RememberSessionRepository {

    /** Revoke reasons (must match the CHECK constraint in V018). */
    public static final String REASON_LOGOUT = "logout";
    public static final String REASON_PASSWORD_RESET = "password_reset";
    public static final String REASON_ADMIN = "admin";
    public static final String REASON_REBIND = "rebind";
    public static final String REASON_REPLACED = "replaced";

    private final DataSource dataSource;

    public RememberSessionRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * Finds the single active (unrevoked) session for a connecting Minecraft profile, if any.
     */
    public Optional<RememberSession> findActiveByMinecraftUuid(UUID minecraftUuid) throws SQLException {
        String sql = "SELECT id, account_id, minecraft_uuid, created_at, last_used_at, revoked_at, revoke_reason "
                + "FROM auth_remember_sessions "
                + "WHERE minecraft_uuid = ? AND revoked_at IS NULL "
                + "LIMIT 1";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, minecraftUuid);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(map(rs));
            }
        }
    }

    /**
     * Records trust for an admitted account on a connecting Minecraft profile.
     *
     * <p>In one transaction: revokes every other active session for this account (portable-rebind
     * semantics, reason {@code rebind}), revokes any pre-existing active session for this exact
     * Minecraft UUID (reason {@code replaced}), then inserts a fresh active row. The result is a
     * single active row for {@code (account, uuid)} and none for the account on other profiles.
     */
    public void recordSession(UUID accountId, UUID minecraftUuid) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            boolean previousAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement revokeOthers = connection.prepareStatement(
                        "UPDATE auth_remember_sessions SET revoked_at = NOW(), revoke_reason = ? "
                                + "WHERE account_id = ? AND minecraft_uuid <> ? AND revoked_at IS NULL")) {
                    revokeOthers.setString(1, REASON_REBIND);
                    revokeOthers.setObject(2, accountId);
                    revokeOthers.setObject(3, minecraftUuid);
                    revokeOthers.executeUpdate();
                }
                try (PreparedStatement revokeThisUuid = connection.prepareStatement(
                        "UPDATE auth_remember_sessions SET revoked_at = NOW(), revoke_reason = ? "
                                + "WHERE minecraft_uuid = ? AND revoked_at IS NULL")) {
                    revokeThisUuid.setString(1, REASON_REPLACED);
                    revokeThisUuid.setObject(2, minecraftUuid);
                    revokeThisUuid.executeUpdate();
                }
                try (PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO auth_remember_sessions (id, account_id, minecraft_uuid, created_at, last_used_at) "
                                + "VALUES (?, ?, ?, NOW(), NOW())")) {
                    insert.setObject(1, UUID.randomUUID());
                    insert.setObject(2, accountId);
                    insert.setObject(3, minecraftUuid);
                    insert.executeUpdate();
                }
                connection.commit();
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(previousAutoCommit);
            }
        }
    }

    /**
     * Revokes every active session for an account (password reset / admin revoke-all).
     *
     * @return number of rows revoked
     */
    public int revokeAllForAccount(UUID accountId, String reason) throws SQLException {
        String sql = "UPDATE auth_remember_sessions SET revoked_at = NOW(), revoke_reason = ? "
                + "WHERE account_id = ? AND revoked_at IS NULL";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, reason);
            statement.setObject(2, accountId);
            return statement.executeUpdate();
        }
    }

    /**
     * Revokes the active session for a single account + Minecraft profile (used by {@code /logout}).
     *
     * @return true if a row was revoked
     */
    public boolean revokeForProfile(UUID accountId, UUID minecraftUuid, String reason) throws SQLException {
        String sql = "UPDATE auth_remember_sessions SET revoked_at = NOW(), revoke_reason = ? "
                + "WHERE account_id = ? AND minecraft_uuid = ? AND revoked_at IS NULL";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, reason);
            statement.setObject(2, accountId);
            statement.setObject(3, minecraftUuid);
            return statement.executeUpdate() > 0;
        }
    }

    /** Updates {@code last_used_at} after a successful auto-login. */
    public void touchLastUsed(UUID sessionId) throws SQLException {
        String sql = "UPDATE auth_remember_sessions SET last_used_at = NOW() WHERE id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, sessionId);
            statement.executeUpdate();
        }
    }

    private static RememberSession map(ResultSet rs) throws SQLException {
        Timestamp revoked = rs.getTimestamp("revoked_at");
        String reason = rs.getString("revoke_reason");
        return new RememberSession(
                rs.getObject("id", UUID.class),
                rs.getObject("account_id", UUID.class),
                rs.getObject("minecraft_uuid", UUID.class),
                toInstant(rs.getTimestamp("created_at")),
                toInstant(rs.getTimestamp("last_used_at")),
                revoked == null ? null : revoked.toInstant(),
                reason
        );
    }

    private static @Nullable Instant toInstant(@Nullable Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
