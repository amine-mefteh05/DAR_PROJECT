package com.resqnet.common.messaging;

import java.time.Instant;

/** Periodic liveness signal of the coordination server (non-persistent, short TTL). */
public record ServerPulse(Instant at, Instant startedAt, int operatorsOnline, int unitsOnline, long eventsPublished) {
}
