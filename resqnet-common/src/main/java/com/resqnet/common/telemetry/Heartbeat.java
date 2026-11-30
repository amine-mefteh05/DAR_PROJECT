package com.resqnet.common.telemetry;

import com.resqnet.common.model.TeamStatus;
import java.time.Instant;

/**
 * Periodic liveness/telemetry datagram sent by every field unit over UDP.
 *
 * @param protocolVersion wire protocol version ({@link HeartbeatCodec#PROTOCOL_VERSION})
 * @param teamCode        sending unit
 * @param bootId          identifies the sender incarnation (changes when the unit restarts)
 * @param sequence        increases monotonically within a bootId; gaps reveal lost datagrams and
 *                        replayed or duplicated datagrams are rejected
 * @param sentAt          sender clock, used to reject stale packets
 * @param status          status as reported by the unit (telemetry only; the server state is authoritative)
 * @param assignmentId    mission currently executed by the unit, if any
 */
public record Heartbeat(int protocolVersion, String teamCode, long bootId, long sequence, Instant sentAt,
                        TeamStatus status, double latitude, double longitude, double speedKmh, double headingDeg,
                        int batteryPercent, Long assignmentId) {
}
