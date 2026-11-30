package com.resqnet.common.dto;

import java.io.Serializable;
import java.time.Instant;
import java.util.List;

/**
 * Recommendation produced by the Python decision engine (CORBA) for one incident.
 * {@code engineComputeMillis} is measured inside the engine; {@code roundTripMillis} by the Java client
 * around the IIOP call, so the difference shows the network and marshalling cost.
 */
public record AllocationAdvice(String incidentCode, List<TeamRecommendation> recommendations,
                               int suggestedTeamCount, int candidatesEvaluated, int candidatesExcluded,
                               List<String> warnings, String summary, double engineComputeMillis,
                               double roundTripMillis, String engineVersion, Instant computedAt)
        implements Serializable {

    public AllocationAdvice {
        recommendations = recommendations == null ? List.of() : List.copyOf(recommendations);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }
}
