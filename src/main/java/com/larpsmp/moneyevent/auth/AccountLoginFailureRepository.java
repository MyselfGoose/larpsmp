package com.larpsmp.moneyevent.auth;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;

/** Failed in-game logins per account, in the database so a restart or a second instance cannot reset them. */
public final class AccountLoginFailureRepository {

    private final DataSource dataSource;

    public AccountLoginFailureRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public int countSince(UUID accountId, long windowSeconds) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT count(*) FROM account_login_failures WHERE account_id = ? "
                             + "AND failed_at > now() - make_interval(secs => ?)")) {
            statement.setObject(1, accountId);
            statement.setDouble(2, windowSeconds);
            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public void record(UUID accountId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO account_login_failures (account_id) VALUES (?)")) {
                insert.setObject(1, accountId);
                insert.executeUpdate();
            }
            // Keep the table small: anything older than a day no longer matters to any window.
            try (PreparedStatement prune = connection.prepareStatement(
                    "DELETE FROM account_login_failures WHERE account_id = ? AND failed_at < now() - interval '1 day'")) {
                prune.setObject(1, accountId);
                prune.executeUpdate();
            }
        }
    }

    public void clear(UUID accountId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM account_login_failures WHERE account_id = ?")) {
            statement.setObject(1, accountId);
            statement.executeUpdate();
        }
    }
}
