package com.larpsmp.moneyevent.policy;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.jetbrains.annotations.Nullable;

/** Reads and writes {@code platform_policy}. Blocking JDBC: call off the main thread. */
public final class PolicyRepository {

    private final DataSource dataSource;

    public PolicyRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public Map<String, String> loadAll() throws SQLException {
        Map<String, String> values = new HashMap<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT key, value FROM platform_policy");
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                values.put(rs.getString(1), rs.getString(2));
            }
        }
        return values;
    }

    public void upsert(String key, String value, @Nullable UUID updatedBy) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO platform_policy (key, value, updated_by) VALUES (?, ?, ?) "
                             + "ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = now(), "
                             + "updated_by = EXCLUDED.updated_by")) {
            statement.setString(1, key);
            statement.setString(2, value);
            statement.setObject(3, updatedBy);
            statement.executeUpdate();
        }
    }

    /** Removes a stored override so the catalogue default applies again. */
    public void delete(String key) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("DELETE FROM platform_policy WHERE key = ?")) {
            statement.setString(1, key);
            statement.executeUpdate();
        }
    }
}
