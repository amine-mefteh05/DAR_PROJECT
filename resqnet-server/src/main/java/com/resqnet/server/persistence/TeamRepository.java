package com.resqnet.server.persistence;

import com.resqnet.common.dto.NewTeamRequest;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.common.model.TeamType;
import com.resqnet.server.persistence.Records.TeamRecord;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class TeamRepository {

    /** Read model: team + its single active mission (guaranteed unique by ux_assignment_active_team). */
    private static final String SELECT_DTO = """
            SELECT t.id, t.code, t.name, t.type, c.code AS center_code, t.status, t.crew_size,
                   t.base_latitude, t.base_longitude, t.latitude, t.longitude, t.link_status, t.last_heartbeat_at,
                   a.id AS assignment_id, i.code AS incident_code, i.latitude AS incident_lat, i.longitude AS incident_lon,
                   (SELECT count(*) FROM assignment m
                     WHERE m.team_id = t.id AND m.assigned_at > now() - interval '24 hours') AS missions_24h,
                   t.updated_at, t.version
            FROM rescue_team t
            JOIN coordination_center c ON c.id = t.center_id
            LEFT JOIN assignment a ON a.team_id = t.id AND a.status IN ('DISPATCHED', 'ON_SCENE')
            LEFT JOIN incident i ON i.id = a.incident_id
            """;

    public List<TeamDto> findAll(Connection c) throws SQLException {
        List<TeamDto> teams = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(SELECT_DTO + " ORDER BY c.code, t.code");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                teams.add(map(rs));
            }
        }
        return teams;
    }

    public Optional<TeamDto> findByCode(Connection c, String code) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SELECT_DTO + " WHERE t.code = ?")) {
            ps.setString(1, code);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    /** Locks the team row until the end of the transaction (serialises concurrent dispatches). */
    public Optional<TeamRecord> lockByCode(Connection c, String code) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT t.id, t.code, t.name, t.type, t.center_id, c.code AS center_code, t.status, t.link_status,
                       t.latitude, t.longitude, t.base_latitude, t.base_longitude
                FROM rescue_team t JOIN coordination_center c ON c.id = t.center_id
                WHERE t.code = ? FOR UPDATE OF t""")) {
            ps.setString(1, code);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new TeamRecord(rs.getInt("id"), rs.getString("code"), rs.getString("name"),
                        TeamType.valueOf(rs.getString("type")), rs.getInt("center_id"), rs.getString("center_code"),
                        TeamStatus.valueOf(rs.getString("status")), LinkStatus.valueOf(rs.getString("link_status")),
                        Rows.point(rs, "latitude", "longitude"), Rows.point(rs, "base_latitude", "base_longitude")));
            }
        }
    }

    public List<String> allCodes(Connection c) throws SQLException {
        List<String> codes = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT code FROM rescue_team ORDER BY code");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                codes.add(rs.getString(1));
            }
        }
        return codes;
    }

    public int insert(Connection c, NewTeamRequest request, int centerId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO rescue_team (code, name, type, center_id, crew_size, base_latitude, base_longitude,
                                         latitude, longitude)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")) {
            ps.setString(1, request.code());
            ps.setString(2, request.name().strip());
            ps.setString(3, request.type().name());
            ps.setInt(4, centerId);
            ps.setInt(5, request.crewSize());
            ps.setDouble(6, request.base().latitude());
            ps.setDouble(7, request.base().longitude());
            ps.setDouble(8, request.base().latitude());
            ps.setDouble(9, request.base().longitude());
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public void updateStatus(Connection c, int teamId, TeamStatus status) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE rescue_team SET status = ?, updated_at = now(), version = version + 1 WHERE id = ?")) {
            ps.setString(1, status.name());
            ps.setInt(2, teamId);
            ps.executeUpdate();
        }
    }

    public void updateStatusAndPosition(Connection c, int teamId, TeamStatus status, GeoPoint position)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                UPDATE rescue_team SET status = ?, latitude = ?, longitude = ?, updated_at = now(),
                       version = version + 1 WHERE id = ?""")) {
            ps.setString(1, status.name());
            ps.setDouble(2, position.latitude());
            ps.setDouble(3, position.longitude());
            ps.setInt(4, teamId);
            ps.executeUpdate();
        }
    }

    /** Telemetry write-behind: position and last heartbeat (not a versioned business change). */
    public void updatePosition(Connection c, String code, GeoPoint position, Instant heartbeatAt) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE rescue_team SET latitude = ?, longitude = ?, last_heartbeat_at = ? WHERE code = ?")) {
            ps.setDouble(1, position.latitude());
            ps.setDouble(2, position.longitude());
            Rows.setInstant(ps, 3, heartbeatAt);
            ps.setString(4, code);
            ps.executeUpdate();
        }
    }

    public void updateLink(Connection c, String code, LinkStatus link, Instant heartbeatAt) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                UPDATE rescue_team SET link_status = ?, last_heartbeat_at = COALESCE(?, last_heartbeat_at),
                       updated_at = now(), version = version + 1 WHERE code = ?""")) {
            ps.setString(1, link.name());
            Rows.setInstant(ps, 2, heartbeatAt);
            ps.setString(3, code);
            ps.executeUpdate();
        }
    }

    /** At startup the link state is unknown until the first heartbeat of each unit arrives. */
    public int resetLinks(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE rescue_team SET link_status = 'UNKNOWN' WHERE link_status <> 'UNKNOWN'")) {
            return ps.executeUpdate();
        }
    }

    private static TeamDto map(ResultSet rs) throws SQLException {
        return new TeamDto(
                rs.getInt("id"),
                rs.getString("code"),
                rs.getString("name"),
                TeamType.valueOf(rs.getString("type")),
                rs.getString("center_code"),
                TeamStatus.valueOf(rs.getString("status")),
                rs.getInt("crew_size"),
                Rows.point(rs, "base_latitude", "base_longitude"),
                Rows.point(rs, "latitude", "longitude"),
                LinkStatus.valueOf(rs.getString("link_status")),
                Rows.instant(rs, "last_heartbeat_at"),
                Rows.nullableLong(rs, "assignment_id"),
                rs.getString("incident_code"),
                Rows.point(rs, "incident_lat", "incident_lon"),
                rs.getInt("missions_24h"),
                Rows.instant(rs, "updated_at"),
                rs.getLong("version"));
    }
}
