package com.resqnet.common.dto;

import com.resqnet.common.model.AssignmentStatus;
import com.resqnet.common.model.TeamType;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/** A team engaged on an incident. Engine fields are null for manual dispatches. */
public record AssignmentDto(
        long id,
        String incidentCode,
        String incidentTitle,
        String teamCode,
        TeamType teamType,
        String teamCenterCode,
        AssignmentStatus status,
        String assignedBy,
        String assigningCenterCode,
        boolean mutualAid,
        Double engineScore,
        String engineRationale,
        Double distanceKm,
        Double etaMinutes,
        Instant assignedAt,
        Instant arrivedAt,
        Instant closedAt) implements Serializable {

    public AssignmentDto {
        Objects.requireNonNull(incidentCode, "incidentCode");
        Objects.requireNonNull(teamCode, "teamCode");
        Objects.requireNonNull(status, "status");
    }
}
