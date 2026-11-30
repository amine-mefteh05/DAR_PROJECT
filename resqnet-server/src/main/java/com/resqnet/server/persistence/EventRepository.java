package com.resqnet.server.persistence;

import com.resqnet.common.dto.SystemEventDto;
import com.resqnet.common.model.EventLevel;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Operational journal (system_event table). */
public final class EventRepository {

    public SystemEventDto insert(Connection c, EventLevel level, String source, String type, String message,
                                 String centerCode, String refCode) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO system_event (level, source, event_type, message, center_code, ref_code)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id, occurred_at""")) {
            ps.setString(1, level.name());
            ps.setString(2, source);
            ps.setString(3, type);
            ps.setString(4, IncidentRepository.truncate(message, 500));
            ps.setString(5, centerCode);
            ps.setString(6, refCode);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return new SystemEventDto(rs.getLong("id"), Rows.instant(rs, "occurred_at"), level, source, type,
                        IncidentRepository.truncate(message, 500), centerCode, refCode);
            }
        }
    }

    public List<SystemEventDto> recent(Connection c, int limit) throws SQLException {
        List<SystemEventDto> result = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT id, occurred_at, level, source, event_type, message, center_code, ref_code
                FROM system_event ORDER BY occurred_at DESC, id DESC LIMIT ?""")) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new SystemEventDto(rs.getLong("id"), Rows.instant(rs, "occurred_at"),
                            EventLevel.valueOf(rs.getString("level")), rs.getString("source"),
                            rs.getString("event_type"), rs.getString("message"), rs.getString("center_code"),
                            rs.getString("ref_code")));
                }
            }
        }
        return result;
    }
}
