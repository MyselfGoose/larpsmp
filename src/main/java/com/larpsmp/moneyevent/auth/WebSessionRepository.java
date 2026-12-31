package com.larpsmp.moneyevent.auth;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;

/**
 * Plugin-side operations on web sessions ({@code web_sessions}).
 *
 * <p>The plugin owns the MFA columns and can revoke sessions on password reset
 * and admin revocation. It uses the owner role, not the web roles.
 */
public final class WebSessionRepository {

    public static final String REASON_PASSWORD_RESET = "password_reset";
    public static final String REASON_ADMIN = "admin";

    private final DataSource dataSource;

    public WebSessionRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public DataSource dataSource() {
        return dataSource;
    }

    /**
     * Revoke all active web sessions for an account.
     * @return the number of sessions revoked
     */
    public int revokeAllForAccount(UUID accountId, String reason) throws SQLException {
        String sql = "UPDATE web_sessions SET revoked_at = NOW(), revoke_reason = ? "
                + "WHERE account_id = ? AND revoked_at IS NULL";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, reason);
            stmt.setObject(2, accountId);
            return stmt.executeUpdate();
        }
    }

    /**
     * Write MFA verification timestamp for a web session (admin elevation).
     * Only the plugin may call this; the web roles cannot UPDATE this column.
     */
    public boolean setMfaVerifiedAt(UUID sessionId, UUID accountId) throws SQLException {
        String sql = "UPDATE web_sessions SET mfa_verified_at = NOW() "
                + "WHERE id = ? AND account_id = ? AND revoked_at IS NULL";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setObject(1, sessionId);
            stmt.setObject(2, accountId);
            return stmt.executeUpdate() > 0;
        }
    }

    /**
     * Write step-up timestamp for a web session.
     */
    public boolean setStepUpAt(UUID sessionId, UUID accountId) throws SQLException {
        String sql = "UPDATE web_sessions SET step_up_at = NOW() "
                + "WHERE id = ? AND account_id = ? AND revoked_at IS NULL";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setObject(1, sessionId);
            stmt.setObject(2, accountId);
            return stmt.executeUpdate() > 0;
        }
    }

    /**
     * Check whether the web_sessions table exists (migration may not have run yet).
     */
    public boolean tableExists() {
        String sql = "SELECT 1 FROM information_schema.tables WHERE table_name = 'web_sessions' LIMIT 1";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            return stmt.executeQuery().next();
        } catch (SQLException e) {
            return false;
        }
    }
}
