package com.resqnet.server.persistence;

import com.resqnet.common.dto.MutualAidDto;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.MutualAidStatus;
import com.resqnet.common.model.Severity;
import com.resqnet.common.model.TeamType;
import com.resqnet.server.persistence.Records.MutualAidRecord;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class MutualAidRepository {

    private static final String SELECT_DTO = """
            SELECT m.id, i.code AS incident_code, i.title AS incident_title, i.category, i.severity,
                   t.code AS team_code, t.type AS team_type, rc.code AS requesting_center, tc.code AS target_center,
                   m.status, m.requested_by, m.message, m.created_at, m.responded_by, m.responded_at,
                   m.response_note, m.assignment_id
            FROM mutual_aid_request m
            JOIN incident i ON i.id = m.incident_id
            JOIN rescue_team t ON t.id = m.team_id
            JOIN coordination_center rc ON rc.id = m.requesting_center_id
            JOIN coordination_center tc ON tc.id = m.target_center_id
            """;

    public long insert(Connection c, long incidentId, int teamId, int requestingCenterId, int targetCenterId,
                       String requestedBy, String message) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO mutual_aid_request (incident_id, team_id, requesting_center_id, target_center_id,
                                                requested_by, message)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id""")) {
            ps.setLong(1, incidentId);
            ps.setInt(2, teamId);
            ps.setInt(3, requestingCenterId);
            ps.setInt(4, targetCenterId);
            ps.setString(5, requestedBy);
            ps.setString(6, IncidentRepository.truncate(message, 300));
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    public Optional<MutualAidRecord> lockById(Connection c, long id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT id, incident_id, team_id, requesting_center_id, target_center_id, status
                FROM mutual_aid_request WHERE id = ? FOR UPDATE""")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new MutualAidRecord(rs.getLong("id"), rs.getLong("incident_id"),
                        rs.getInt("team_id"), rs.getInt("requesting_center_id"), rs.getInt("target_center_id"),
                        MutualAidStatus.valueOf(rs.getString("status"))));
            }
        }
    }

    public void respond(Connection c, long id, MutualAidStatus status, String respondedBy, String note,
                        Long assignmentId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                UPDATE mutual_aid_request SET status = ?, responded_by = ?, responded_at = now(), response_note = ?,
                       assignment_id = ?
                WHERE id = ?""")) {
            ps.setString(1, status.name());
            ps.setString(2, respondedBy);
            ps.setString(3, IncidentRepository.truncate(note, 300));
            if (assignmentId == null) {
                ps.setNull(4, Types.BIGINT);
            } else {
                ps.setLong(4, assignmentId);
            }
            ps.setLong(5, id);
            ps.executeUpdate();
        }
    }

    /** Pending requests that became pointless (incident closed, team engaged elsewhere) are cancelled. */
    public List<Long> cancelPendingForIncident(Connection c, long incidentId, String reason) throws SQLException {
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                UPDATE mutual_aid_request SET status = 'CANCELLED', responded_by = 'system', responded_at = now(),
                       response_note = ?
                WHERE incident_id = ? AND status = 'PENDING' RETURNING id""")) {
            ps.setString(1, reason);
            ps.setLong(2, incidentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getLong(1));
                }
            }
        }
        return ids;
    }

    public Optional<MutualAidDto> findById(Connection c, long id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SELECT_DTO + " WHERE m.id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public List<MutualAidDto> findForCenter(Connection c, int centerId, boolean openOnly) throws SQLException {
        List<MutualAidDto> result = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(SELECT_DTO
                + " WHERE (m.requesting_center_id = ? OR m.target_center_id = ?)"
                + (openOnly ? " AND m.status = 'PENDING'" : "")
                + " ORDER BY m.created_at DESC LIMIT 100")) {
            ps.setInt(1, centerId);
            ps.setInt(2, centerId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(map(rs));
                }
            }
        }
        return result;
    }

    private static MutualAidDto map(ResultSet rs) throws SQLException {
        return new MutualAidDto(
                rs.getLong("id"),
                rs.getString("incident_code"),
                rs.getString("incident_title"),
                IncidentCategory.valueOf(rs.getString("category")),
                Severity.ofLevel(rs.getInt("severity")),
                rs.getString("team_code"),
                TeamType.valueOf(rs.getString("team_type")),
                rs.getString("requesting_center"),
                rs.getString("target_center"),
                MutualAidStatus.valueOf(rs.getString("status")),
                rs.getString("requested_by"),
                rs.getString("message"),
                Rows.instant(rs, "created_at"),
                rs.getString("responded_by"),
                Rows.instant(rs, "responded_at"),
                rs.getString("response_note"),
                Rows.nullableLong(rs, "assignment_id"));
    }
}
