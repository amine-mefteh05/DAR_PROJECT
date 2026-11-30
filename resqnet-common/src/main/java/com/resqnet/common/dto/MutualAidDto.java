package com.resqnet.common.dto;

import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.MutualAidStatus;
import com.resqnet.common.model.Severity;
import com.resqnet.common.model.TeamType;
import java.io.Serializable;
import java.time.Instant;

/** A request from one coordination center to borrow a team from another center. */
public record MutualAidDto(
        long id,
        String incidentCode,
        String incidentTitle,
        IncidentCategory category,
        Severity severity,
        String teamCode,
        TeamType teamType,
        String requestingCenter,
        String targetCenter,
        MutualAidStatus status,
        String requestedBy,
        String message,
        Instant createdAt,
        String respondedBy,
        Instant respondedAt,
        String responseNote,
        Long assignmentId) implements Serializable {
}
