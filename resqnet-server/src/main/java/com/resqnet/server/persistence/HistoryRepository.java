package com.resqnet.server.persistence;

import com.resqnet.common.dto.HistoryEntryDto;
import com.resqnet.common.model.IncidentStatus;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Append-only audit trail of incidents. */
public final class HistoryRepository {

    public void insert(Connection c, long incidentId, String action, IncidentStatus from, IncidentStatus to,
                       String actor, String details) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO incident_history (incident_id, action, from_status, to_status, actor, details)
                VALUES (?, ?, ?, ?, ?, ?)""")) {
            ps.setLong(1, incidentId);
            ps.setString(2, action);
            ps.setString(3, from == null ? null : from.name());
            ps.setString(4, to == null ? null : to.name());
            ps.setString(5, actor);
            ps.setString(6, IncidentRepository.truncate(details, 500));
            ps.executeUpdate();
        }
    }

    public List<HistoryEntryDto> findByIncident(Connection c, long incidentId) throws SQLException {
        List<HistoryEntryDto> result = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT id, occurred_at, action, from_status, to_status, actor, details
                FROM incident_history WHERE incident_id = ? ORDER BY occurred_at, id""")) {
            ps.setLong(1, incidentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new HistoryEntryDto(rs.getLong("id"), Rows.instant(rs, "occurred_at"),
                            rs.getString("action"), Rows.enumValue(rs, "from_status", IncidentStatus.class),
                            Rows.enumValue(rs, "to_status", IncidentStatus.class), rs.getString("actor"),
                            rs.getString("details")));
                }
            }
        }
        return result;
    }
}
