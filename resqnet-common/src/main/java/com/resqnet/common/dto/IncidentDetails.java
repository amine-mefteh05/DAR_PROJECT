package com.resqnet.common.dto;

import java.io.Serializable;
import java.util.List;
import java.util.Objects;

/** Incident with its assignments and full history. */
public record IncidentDetails(IncidentDto incident, List<AssignmentDto> assignments, List<HistoryEntryDto> history)
        implements Serializable {

    public IncidentDetails {
        Objects.requireNonNull(incident, "incident");
        assignments = assignments == null ? List.of() : List.copyOf(assignments);
        history = history == null ? List.of() : List.copyOf(history);
    }
}
