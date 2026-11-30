package com.resqnet.common.dto;

import com.resqnet.common.model.HealthState;
import java.io.Serializable;
import java.time.Instant;

/** Health of one distributed component, as probed by the coordination server. */
public record ServiceHealth(String id, String name, String technology, HealthState state, String endpoint,
                            Double latencyMillis, String detail, Instant checkedAt, Instant since)
        implements Serializable {
}
