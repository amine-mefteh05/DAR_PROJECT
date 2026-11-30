package com.resqnet.server.persistence;

import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.dto.NewIncidentRequest;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.Severity;
import com.resqnet.server.persistence.Records.IncidentRecord;
import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public final class IncidentRepository {

    private static final String ACTIVE = "('REPORTED', 'DISPATCHED', 'ON_SCENE')";

    private static final String SELECT_DTO = """
            SELECT i.id, i.code, i.title, i.category, i.severity, i.status, i.description, i.address,
                   i.latitude, i.longitude, i.estimated_victims, c.code AS center_code, i.reported_by,
                   i.reported_at, i.updated_at, i.resolved_at, i.priority_score, i.priority_rank,
                   i.priority_rationale, i.version,
                   ARRAY(SELECT t.code FROM assignment a JOIN rescue_team t ON t.id = a.team_id
                         WHERE a.incident_id = i.id AND a.status IN ('DISPATCHED', 'ON_SCENE')
                         ORDER BY t.code) AS engaged
            FROM incident i JOIN coordination_center c ON c.id = i.center_id
            """;

    public List<IncidentDto> find(Connection c, boolean activeOnly, int limit) throws SQLException {
        String sql = SELECT_DTO + (activeOnly ? " WHERE i.status IN " + ACTIVE : "")
                + " ORDER BY i.reported_at DESC LIMIT ?";
        List<IncidentDto> result = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(map(rs));
                }
            }
        }
        return result;
    }

    public Optional<IncidentDto> findByCode(Connection c, String code) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SELECT_DTO + " WHERE i.code = ?")) {
            ps.setString(1, code);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public Optional<IncidentDto> findById(Connection c, long id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SELECT_DTO + " WHERE i.id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    /** Locks the incident row; callers always lock the incident before the team to avoid deadlocks. */
    public Optional<IncidentRecord> lockByCode(Connection c, String code) throws SQLException {
        return lock(c, "i.code = ?", ps -> ps.setString(1, code));
    }

    public Optional<IncidentRecord> lockById(Connection c, long id) throws SQLException {
        return lock(c, "i.id = ?", ps -> ps.setLong(1, id));
    }

    private Optional<IncidentRecord> lock(Connection c, String where, Binder binder) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT i.id, i.code, i.title, i.category, i.severity, i.status, i.center_id, c.code AS center_code,
                       i.latitude, i.longitude
                FROM incident i JOIN coordination_center c ON c.id = i.center_id
                WHERE %s FOR UPDATE OF i""".formatted(where))) {
            binder.bind(ps);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new IncidentRecord(rs.getLong("id"), rs.getString("code"), rs.getString("title"),
                        IncidentCategory.valueOf(rs.getString("category")), Severity.ofLevel(rs.getInt("severity")),
                        IncidentStatus.valueOf(rs.getString("status")), rs.getInt("center_id"),
                        rs.getString("center_code"), Rows.point(rs, "latitude", "longitude")));
            }
        }
    }

    public long insert(Connection c, NewIncidentRequest request, int centerId, String reportedBy) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO incident (code, title, category, severity, description, address, latitude, longitude,
                                      estimated_victims, center_id, reported_by)
                VALUES ('INC-' || to_char(now(), 'YYYY') || '-' || lpad(nextval('incident_number_seq')::text, 4, '0'),
                        ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id""")) {
            ps.setString(1, request.title().strip());
            ps.setString(2, request.category().name());
            ps.setInt(3, request.severity().level());
            setNullableText(ps, 4, request.description());
            setNullableText(ps, 5, request.address());
            ps.setDouble(6, request.location().latitude());
            ps.setDouble(7, request.location().longitude());
            ps.setInt(8, request.estimatedVictims());
            ps.setInt(9, centerId);
            ps.setString(10, reportedBy);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    public void updateStatus(Connection c, long id, IncidentStatus status) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                UPDATE incident SET status = ?,
                       resolved_at = CASE WHEN ? IN ('RESOLVED', 'CANCELLED') THEN now()
                                          WHEN ? = 'CLOSED' THEN COALESCE(resolved_at, now())
                                          ELSE NULL END,
                       updated_at = now(), version = version + 1
                WHERE id = ?""")) {
            ps.setString(1, status.name());
            ps.setString(2, status.name());
            ps.setString(3, status.name());
            ps.setLong(4, id);
            ps.executeUpdate();
        }
    }

    /** Bumps the version when derived data (engaged teams, notes) changes, so consumers see a newer snapshot. */
    public void touch(Connection c, long id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE incident SET updated_at = now(), version = version + 1 WHERE id = ?")) {
            ps.setLong(1, id);
            ps.executeUpdate();
        }
    }

    /** Stores the latest triage ranking and clears the rank of incidents that are no longer active. */
    public void updatePriorities(Connection c, List<IncidentPriorityDto> priorities) throws SQLException {
        try (PreparedStatement clear = c.prepareStatement("""
                UPDATE incident SET priority_rank = NULL, priority_score = NULL, priority_rationale = NULL,
                       priority_at = NULL
                WHERE priority_rank IS NOT NULL AND status NOT IN """ + ACTIVE)) {
            clear.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement("""
                UPDATE incident SET priority_score = ?, priority_rank = ?, priority_rationale = ?, priority_at = ?
                WHERE code = ?""")) {
            for (IncidentPriorityDto p : priorities) {
                ps.setDouble(1, p.score());
                ps.setInt(2, p.rank());
                ps.setString(3, truncate(p.rationale(), 300));
                Rows.setInstant(ps, 4, p.computedAt());
                ps.setString(5, p.incidentCode());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    public List<IncidentPriorityDto> findPriorities(Connection c) throws SQLException {
        List<IncidentPriorityDto> result = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT code, priority_score, priority_rank, priority_rationale, priority_at FROM incident
                WHERE priority_rank IS NOT NULL AND status IN %s ORDER BY priority_rank""".formatted(ACTIVE));
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(new IncidentPriorityDto(rs.getString("code"), rs.getDouble("priority_score"),
                        rs.getInt("priority_rank"), rs.getString("priority_rationale"),
                        Rows.instant(rs, "priority_at")));
            }
        }
        return result;
    }

    private static IncidentDto map(ResultSet rs) throws SQLException {
        Array engaged = rs.getArray("engaged");
        List<String> engagedTeams = engaged == null ? List.of() : Arrays.asList((String[]) engaged.getArray());
        return new IncidentDto(
                rs.getLong("id"),
                rs.getString("code"),
                rs.getString("title"),
                IncidentCategory.valueOf(rs.getString("category")),
                Severity.ofLevel(rs.getInt("severity")),
                IncidentStatus.valueOf(rs.getString("status")),
                rs.getString("description"),
                rs.getString("address"),
                Rows.point(rs, "latitude", "longitude"),
                rs.getInt("estimated_victims"),
                rs.getString("center_code"),
                rs.getString("reported_by"),
                Rows.instant(rs, "reported_at"),
                Rows.instant(rs, "updated_at"),
                Rows.instant(rs, "resolved_at"),
                engagedTeams,
                Rows.nullableDouble(rs, "priority_score"),
                Rows.nullableInt(rs, "priority_rank"),
                rs.getString("priority_rationale"),
                rs.getLong("version"));
    }

    private static void setNullableText(PreparedStatement ps, int index, String value) throws SQLException {
        if (value == null || value.isBlank()) {
            ps.setNull(index, Types.VARCHAR);
        } else {
            ps.setString(index, value.strip());
        }
    }

    static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }

    @FunctionalInterface
    private interface Binder {
        void bind(PreparedStatement ps) throws SQLException;
    }
}
