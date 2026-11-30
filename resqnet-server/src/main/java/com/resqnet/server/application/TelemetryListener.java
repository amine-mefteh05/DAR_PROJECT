package com.resqnet.server.application;

import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.telemetry.Heartbeat;
import java.time.Duration;
import java.time.Instant;

/** Callbacks of the UDP heartbeat monitor. Implementations must return quickly and never throw. */
public interface TelemetryListener {

    void onHeartbeat(Heartbeat heartbeat, Instant receivedAt);

    void onLinkUp(String teamCode, LinkStatus previous, Instant at);

    void onLinkLost(String teamCode, Instant lastSeen, Duration silence);
}
