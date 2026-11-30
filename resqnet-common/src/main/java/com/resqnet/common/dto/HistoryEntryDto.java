package com.resqnet.common.dto;

import com.resqnet.common.model.IncidentStatus;
import java.io.Serializable;
import java.time.Instant;

/** One line of an incident's audit trail. */
public record HistoryEntryDto(long id, Instant at, String action, IncidentStatus fromStatus,
                              IncidentStatus toStatus, String actor, String details) implements Serializable {
}
