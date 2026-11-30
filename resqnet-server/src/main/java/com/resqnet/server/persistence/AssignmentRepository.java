package com.resqnet.server.persistence;

import com.resqnet.common.dto.AssignmentDto;
import com.resqnet.common.model.AssignmentStatus;
import com.resqnet.common.model.TeamType;
import com.resqnet.server.persistence.Records.AssignmentRecord;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class AssignmentRepository {

    private static final String SELECT_DTO = """
            SELECT a.id, i.code AS incident_code, i.title AS incident_title, t.code AS team_code, t.type AS team_type,
                   tc.code AS team_center_code, a.status, a.assigned_by, ac.code AS assigning_center_code,
                   a.mutual_aid, a.engine_score, a.engine_rationale, a.distance_km, a.eta_minutes,
                   a.assigned_at, a.arrived_at, a.closed_at
            FROM assignment a
            JOIN incident i ON i.id = a.incident_id
            JOIN rescue_team t ON t.id = a.team_id
            JOIN coordination_center tc ON tc.id = t.center_id
            JOIN coordination_center ac ON ac.id = a.assigning_center_id
            """;

    /** Engine fields are optional: a manual dispatch (engine offline) has no score. */
    public record NewAssignment(long incidentId, int teamId, String assignedBy, int assigningCenterId,
                                boolean mutualAid, Double engineScore, String engineRationale, Double distanceKm,
                                Double etaMinutes) {
    }

    public long insert(Connection c, NewAssignment a) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO assignment (incident_id, team_id, assigned_by, assigning_center_id, mutual_aid,
                                        engine_score, engine_rationale, distance_km, eta_minutes)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")) {
            ps.setLong(1, a.incidentId());
            ps.setInt(2, a.teamId());
            ps.setString(3, a.assignedBy());
            ps.setInt(4, a.assigningCenterId());
            ps.setBoolean(5, a.mutualAid());
            Rows.setNullableDouble(ps, 6, a.engineScore());
            ps.setString(7, IncidentRepository.truncate(a.engineRationale(), 500));
            Rows.setNullableDouble(ps, 8, a.distanceKm());
            Rows.setNullableDouble(ps, 9, a.etaMinutes());
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    public Optional<AssignmentDto> findById(Connection c, long id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SELECT_DTO + " WHERE a.id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public List<AssignmentDto> findByIncident(Connection c, long incidentId) throws SQLException {
        return list(c, SELECT_DTO + " WHERE a.incident_id = ? ORDER BY a.assigned_at", incidentId);
    }

    public List<AssignmentDto> findActive(Connection c) throws SQLException {
        List<AssignmentDto> result = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                SELECT_DTO + " WHERE a.status IN ('DISPATCHED', 'ON_SCENE') ORDER BY a.assigned_at DESC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(map(rs));
            }
        }
        return result;
    }

    /** Raw lookup of an assignment, used with the incident/team rows locked beforehand. */
    public Optional<AssignmentRecord> findRecord(Connection c, long id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT a.id, a.incident_id, a.team_id, t.code AS team_code, a.status
                FROM assignment a JOIN rescue_team t ON t.id = a.team_id WHERE a.id = ?""")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(record(rs)) : Optional.empty();
            }
        }
    }

    public Optional<AssignmentRecord> findActiveByTeam(Connection c, int teamId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT a.id, a.incident_id, a.team_id, t.code AS team_code, a.status
                FROM assignment a JOIN rescue_team t ON t.id = a.team_id
                WHERE a.team_id = ? AND a.status IN ('DISPATCHED', 'ON_SCENE')""")) {
            ps.setInt(1, teamId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(record(rs)) : Optional.empty();
            }
        }
    }

    public List<AssignmentRecord> findActiveByIncident(Connection c, long incidentId) throws SQLException {
        List<AssignmentRecord> result = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT a.id, a.incident_id, a.team_id, t.code AS team_code, a.status
                FROM assignment a JOIN rescue_team t ON t.id = a.team_id
                WHERE a.incident_id = ? AND a.status IN ('DISPATCHED', 'ON_SCENE') ORDER BY t.code""")) {
            ps.setLong(1, incidentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(record(rs));
                }
            }
        }
        return result;
    }

    public void markOnScene(Connection c, long id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE assignment SET status = 'ON_SCENE', arrived_at = now() WHERE id = ? AND status = 'DISPATCHED'")) {
            ps.setLong(1, id);
            ps.executeUpdate();
        }
    }

    public void close(Connection c, long id, AssignmentStatus finalStatus) throws SQLException {
        if (finalStatus.isActive()) {
            throw new IllegalArgumentException("Not a final status: " + finalStatus);
        }
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE assignment SET status = ?, closed_at = now() WHERE id = ? AND status IN ('DISPATCHED', 'ON_SCENE')")) {
            ps.setString(1, finalStatus.name());
            ps.setLong(2, id);
            ps.executeUpdate();
        }
    }

    private List<AssignmentDto> list(Connection c, String sql, long param) throws SQLException {
        List<AssignmentDto> result = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(map(rs));
                }
            }
        }
        return result;
    }

    private static AssignmentRecord record(ResultSet rs) throws SQLException {
        return new AssignmentRecord(rs.getLong("id"), rs.getLong("incident_id"), rs.getInt("team_id"),
                rs.getString("team_code"), AssignmentStatus.valueOf(rs.getString("status")));
    }

    private static AssignmentDto map(ResultSet rs) throws SQLException {
        return new AssignmentDto(
                rs.getLong("id"),
                rs.getString("incident_code"),
                rs.getString("incident_title"),
                rs.getString("team_code"),
                TeamType.valueOf(rs.getString("team_type")),
                rs.getString("team_center_code"),
                AssignmentStatus.valueOf(rs.getString("status")),
                rs.getString("assigned_by"),
                rs.getString("assigning_center_code"),
                rs.getBoolean("mutual_aid"),
                Rows.nullableDouble(rs, "engine_score"),
                rs.getString("engine_rationale"),
                Rows.nullableDouble(rs, "distance_km"),
                Rows.nullableDouble(rs, "eta_minutes"),
                Rows.instant(rs, "assigned_at"),
                Rows.instant(rs, "arrived_at"),
                Rows.instant(rs, "closed_at"));
    }
}
