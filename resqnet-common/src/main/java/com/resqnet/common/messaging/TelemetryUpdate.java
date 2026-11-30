package com.resqnet.common.messaging;

import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.TeamStatus;
import java.time.Instant;

/** Live position/link update of a field unit, derived from UDP heartbeats (non-persistent JMS event). */
public record TelemetryUpdate(String teamCode, GeoPoint position, TeamStatus reportedStatus, double speedKmh,
                              double headingDeg, int batteryPercent, LinkStatus link, Instant at) {
}
