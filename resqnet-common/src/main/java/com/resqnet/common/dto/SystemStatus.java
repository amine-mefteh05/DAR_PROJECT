package com.resqnet.common.dto;

import java.io.Serializable;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Global technical status: per-service health, telemetry and distributed-call counters. */
public record SystemStatus(List<ServiceHealth> services, TelemetryStats telemetry, Map<String, Long> counters,
                           Instant serverStartedAt, int operatorsOnline, Instant generatedAt) implements Serializable {

    public SystemStatus {
        services = services == null ? List.of() : List.copyOf(services);
        counters = counters == null ? Map.of() : Map.copyOf(counters);
    }
}
