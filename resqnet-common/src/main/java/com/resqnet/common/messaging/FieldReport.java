package com.resqnet.common.messaging;

import com.resqnet.common.model.GeoPoint;
import java.time.Instant;
import java.util.Objects;

/**
 * Reliable report from a field unit to the coordination server (field-reports queue). Mission-critical
 * state changes travel here, never over UDP: heartbeats are only telemetry.
 */
public record FieldReport(ReportType type, String teamCode, Long assignmentId, GeoPoint position, Instant at,
                          String note) {

    public FieldReport {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(teamCode, "teamCode");
    }

    public enum ReportType {
        ORDER_ACKNOWLEDGED,
        ARRIVED_ON_SCENE,
        RETURNED_TO_BASE
    }
}
