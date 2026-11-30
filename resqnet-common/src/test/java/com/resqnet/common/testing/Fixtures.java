package com.resqnet.common.testing;

import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.Severity;
import java.time.Instant;
import java.util.List;

/** Shared test data (published in the resqnet-common test-jar). */
public final class Fixtures {

    private Fixtures() {
    }

    public static IncidentDto incident() {
        Instant t = Instant.parse("2026-11-30T09:00:00Z");
        return new IncidentDto(7, "INC-2026-0007", "Warehouse fire", IncidentCategory.FIRE, Severity.CRITICAL,
                IncidentStatus.DISPATCHED, "Smoke visible", "Charguia 1", new GeoPoint(36.838, 10.205), 3, "ARI",
                "ari.dispatch", t, t.plusSeconds(60), null, List.of("FIR-03"), 91.5, 1, "CRITICAL fire", 4);
    }
}
