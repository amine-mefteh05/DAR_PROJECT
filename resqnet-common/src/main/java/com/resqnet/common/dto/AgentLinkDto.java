package com.resqnet.common.dto;

import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.TeamStatus;
import java.io.Serializable;
import java.time.Instant;

/** UDP link statistics of one field unit, maintained by the heartbeat monitor. */
public record AgentLinkDto(String teamCode, LinkStatus link, Instant lastSeen, long lastSequence,
                           long packetsReceived, long packetsMissed, double lossRate, TeamStatus reportedStatus,
                           GeoPoint position, Integer batteryPercent, Double speedKmh) implements Serializable {
}
