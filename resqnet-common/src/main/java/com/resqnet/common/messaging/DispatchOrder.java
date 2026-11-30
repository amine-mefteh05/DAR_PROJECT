package com.resqnet.common.messaging;

import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.Severity;
import java.time.Instant;
import java.util.Objects;

/**
 * Order sent by the coordination server to one field unit over the dispatch queue (point-to-point,
 * persistent, with a time-to-live so that stale orders expire if the unit stays offline).
 */
public record DispatchOrder(OrderType type, long assignmentId, String teamCode, String incidentCode,
                            String incidentTitle, IncidentCategory category, Severity severity,
                            GeoPoint destination, String instructions, String issuedBy, Instant issuedAt) {

    public DispatchOrder {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(teamCode, "teamCode");
    }

    public enum OrderType {
        /** Go to the incident location. */
        DISPATCH,
        /** Mission over or cancelled: return to base. */
        RECALL
    }
}
