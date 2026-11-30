package com.resqnet.server.persistence;

import com.resqnet.common.model.OperatorRole;
import com.resqnet.server.persistence.Records.OperatorRecord;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

public final class OperatorRepository {

    public Optional<OperatorRecord> findByUsername(Connection c, String username) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT id, username, display_name, role, center_id, password_hash, active
                FROM operator_account WHERE username = ?""")) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new OperatorRecord(rs.getInt("id"), rs.getString("username"),
                        rs.getString("display_name"), OperatorRole.valueOf(rs.getString("role")),
                        rs.getInt("center_id"), rs.getString("password_hash"), rs.getBoolean("active")));
            }
        }
    }
}
