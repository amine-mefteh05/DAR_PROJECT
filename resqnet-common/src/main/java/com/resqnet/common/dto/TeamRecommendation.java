package com.resqnet.common.dto;

import com.resqnet.common.model.TeamType;
import java.io.Serializable;
import java.util.List;

/** A candidate team ranked by the CORBA decision engine, enriched by the server with team details. */
public record TeamRecommendation(String teamCode, String teamName, TeamType teamType, String centerCode,
                                 double score, double distanceKm, double etaMinutes, boolean crossCenter,
                                 List<ScoreFactor> factors, String rationale) implements Serializable {

    public TeamRecommendation {
        factors = factors == null ? List.of() : List.copyOf(factors);
    }
}
