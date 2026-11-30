package com.resqnet.server.persistence;

import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.Severity;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Aggregations behind the dashboard and the coordination-center overview (computed by PostgreSQL). */
public final class StatsRepository {

    public record IncidentFigures(int total, int active, int critical, int resolvedToday, Double avgResponseMinutes) {
    }

    public record TeamFigures(int total, int available, int engaged, int outOfService, int online, int lost) {
    }

    public record CenterFigures(int activeIncidents, int criticalIncidents, int teamsTotal, int teamsAvailable,
                                int teamsEngaged, int teamsOffline, int aidPendingIn, int aidPendingOut) {
    }

    public IncidentFigures incidentFigures(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT count(*) AS total,
                       count(*) FILTER (WHERE status IN ('REPORTED', 'DISPATCHED', 'ON_SCENE')) AS active,
                       count(*) FILTER (WHERE status IN ('REPORTED', 'DISPATCHED', 'ON_SCENE') AND severity = 4) AS critical,
                       count(*) FILTER (WHERE status IN ('RESOLVED', 'CLOSED') AND resolved_at >= date_trunc('day', now())) AS resolved_today,
                       (SELECT avg(extract(epoch FROM (arrived_at - assigned_at)) / 60.0) FROM assignment
                         WHERE arrived_at IS NOT NULL AND assigned_at > now() - interval '24 hours') AS avg_response
                FROM incident""");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return new IncidentFigures(rs.getInt("total"), rs.getInt("active"), rs.getInt("critical"),
                    rs.getInt("resolved_today"), Rows.nullableDouble(rs, "avg_response"));
        }
    }

    public TeamFigures teamFigures(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT count(*) AS total,
                       count(*) FILTER (WHERE status IN ('AVAILABLE', 'RETURNING')) AS available,
                       count(*) FILTER (WHERE status IN ('EN_ROUTE', 'ON_SCENE')) AS engaged,
                       count(*) FILTER (WHERE status = 'OUT_OF_SERVICE') AS out_of_service,
                       count(*) FILTER (WHERE link_status = 'ONLINE') AS online,
                       count(*) FILTER (WHERE link_status = 'LOST') AS lost
                FROM rescue_team""");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return new TeamFigures(rs.getInt("total"), rs.getInt("available"), rs.getInt("engaged"),
                    rs.getInt("out_of_service"), rs.getInt("online"), rs.getInt("lost"));
        }
    }

    public Map<IncidentCategory, Integer> activeByCategory(Connection c) throws SQLException {
        Map<IncidentCategory, Integer> result = new EnumMap<>(IncidentCategory.class);
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT category, count(*) FROM incident
                WHERE status IN ('REPORTED', 'DISPATCHED', 'ON_SCENE') GROUP BY category""");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.put(IncidentCategory.valueOf(rs.getString(1)), rs.getInt(2));
            }
        }
        return result;
    }

    public Map<Severity, Integer> activeBySeverity(Connection c) throws SQLException {
        Map<Severity, Integer> result = new EnumMap<>(Severity.class);
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT severity, count(*) FROM incident
                WHERE status IN ('REPORTED', 'DISPATCHED', 'ON_SCENE') GROUP BY severity""");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.put(Severity.ofLevel(rs.getInt(1)), rs.getInt(2));
            }
        }
        return result;
    }

    /** Incidents reported per hour over the last 24 hours, oldest bucket first (24 values). */
    public List<Integer> reportedLast24h(Connection c) throws SQLException {
        List<Integer> buckets = new ArrayList<>(24);
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT h.bucket, count(i.id)
                FROM generate_series(date_trunc('hour', now()) - interval '23 hours', date_trunc('hour', now()),
                                     interval '1 hour') AS h(bucket)
                LEFT JOIN incident i ON date_trunc('hour', i.reported_at) = h.bucket
                GROUP BY h.bucket ORDER BY h.bucket""");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                buckets.add(rs.getInt(2));
            }
        }
        return buckets;
    }

    public Map<String, CenterFigures> centerFigures(Connection c) throws SQLException {
        Map<String, CenterFigures> result = new HashMap<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT c.code,
                  (SELECT count(*) FROM incident i WHERE i.center_id = c.id
                     AND i.status IN ('REPORTED', 'DISPATCHED', 'ON_SCENE')) AS active_incidents,
                  (SELECT count(*) FROM incident i WHERE i.center_id = c.id AND i.severity = 4
                     AND i.status IN ('REPORTED', 'DISPATCHED', 'ON_SCENE')) AS critical_incidents,
                  (SELECT count(*) FROM rescue_team t WHERE t.center_id = c.id) AS teams_total,
                  (SELECT count(*) FROM rescue_team t WHERE t.center_id = c.id
                     AND t.status IN ('AVAILABLE', 'RETURNING')) AS teams_available,
                  (SELECT count(*) FROM rescue_team t WHERE t.center_id = c.id
                     AND t.status IN ('EN_ROUTE', 'ON_SCENE')) AS teams_engaged,
                  (SELECT count(*) FROM rescue_team t WHERE t.center_id = c.id AND t.link_status <> 'ONLINE') AS teams_offline,
                  (SELECT count(*) FROM mutual_aid_request m WHERE m.target_center_id = c.id
                     AND m.status = 'PENDING') AS aid_in,
                  (SELECT count(*) FROM mutual_aid_request m WHERE m.requesting_center_id = c.id
                     AND m.status = 'PENDING') AS aid_out
                FROM coordination_center c""");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.put(rs.getString("code"), new CenterFigures(rs.getInt("active_incidents"),
                        rs.getInt("critical_incidents"), rs.getInt("teams_total"), rs.getInt("teams_available"),
                        rs.getInt("teams_engaged"), rs.getInt("teams_offline"), rs.getInt("aid_in"),
                        rs.getInt("aid_out")));
            }
        }
        return result;
    }
}
