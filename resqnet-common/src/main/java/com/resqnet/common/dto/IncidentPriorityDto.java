package com.resqnet.common.dto;

import java.io.Serializable;
import java.time.Instant;

/** Triage result for one active incident (rank 1 = most urgent). */
public record IncidentPriorityDto(String incidentCode, double score, int rank, String rationale, Instant computedAt)
        implements Serializable {
}
