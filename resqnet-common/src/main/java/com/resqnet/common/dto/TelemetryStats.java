package com.resqnet.common.dto;

import java.io.Serializable;

/** Aggregate statistics of the UDP heartbeat channel. */
public record TelemetryStats(int port, long timeoutMillis, long packetsAccepted, long packetsRejected,
                             long packetsMissed, int unitsOnline, int unitsLost, int unitsUnknown)
        implements Serializable {
}
