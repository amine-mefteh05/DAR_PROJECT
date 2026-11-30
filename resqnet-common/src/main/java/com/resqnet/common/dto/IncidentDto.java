package com.resqnet.common.dto;

import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.Severity;
import java.io.Serializable;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Snapshot of an incident. Also used as JMS event payload; {@code version} lets consumers discard
 * out-of-order (older) updates.
 */
public record IncidentDto(
        long id,
        String code,
        String title,
        IncidentCategory category,
        Severity severity,
        IncidentStatus status,
        String description,
        String address,
        GeoPoint location,
        int estimatedVictims,
        String centerCode,
        String reportedBy,
        Instant reportedAt,
        Instant updatedAt,
        Instant resolvedAt,
        List<String> engagedTeams,
        Double priorityScore,
        Integer priorityRank,
        String priorityRationale,
        long version) implements Serializable {

    public IncidentDto {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(location, "location");
        engagedTeams = engagedTeams == null ? List.of() : List.copyOf(engagedTeams);
    }

    public boolean isActive() {
        return status.isActive();
    }
}
