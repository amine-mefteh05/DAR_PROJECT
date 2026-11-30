package com.resqnet.common.dto;

import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.Severity;
import java.io.Serializable;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Key figures of the overview dashboard, aggregated by SQL from persisted data.
 * {@code reportedLast24h} holds 24 hourly buckets, oldest first.
 */
public record DashboardSnapshot(
        int incidentsTotal,
        int incidentsActive,
        int incidentsCritical,
        int incidentsResolvedToday,
        int teamsTotal,
        int teamsAvailable,
        int teamsEngaged,
        int teamsOutOfService,
        int unitsOnline,
        int unitsLost,
        Map<IncidentCategory, Integer> activeByCategory,
        Map<Severity, Integer> activeBySeverity,
        List<Integer> reportedLast24h,
        Double avgResponseMinutes,
        Instant generatedAt) implements Serializable {

    public DashboardSnapshot {
        activeByCategory = activeByCategory == null ? Map.of() : Map.copyOf(activeByCategory);
        activeBySeverity = activeBySeverity == null ? Map.of() : Map.copyOf(activeBySeverity);
        reportedLast24h = reportedLast24h == null ? List.of() : List.copyOf(reportedLast24h);
    }
}
