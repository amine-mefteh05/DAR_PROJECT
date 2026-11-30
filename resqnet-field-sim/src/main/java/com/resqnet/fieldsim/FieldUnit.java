package com.resqnet.fieldsim;

import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.geo.GeoMath;
import com.resqnet.common.messaging.DispatchOrder;
import com.resqnet.common.messaging.FieldReport;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.common.model.TeamType;
import com.resqnet.common.telemetry.Heartbeat;
import com.resqnet.common.telemetry.HeartbeatCodec;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/**
 * SIMULATION of one rescue vehicle: position, movement towards its destination, mission state and the
 * state of its radio link. Thread-safe (JMS listener threads and the simulation clock both touch it).
 */
final class FieldUnit {

    private static final double ARRIVAL_THRESHOLD_KM = 0.03;

    private final String code;
    private final TeamType type;
    private final GeoPoint base;
    private TeamStatus status;
    private GeoPoint position;
    private GeoPoint destination;
    private Long assignmentId;
    private String incidentCode;
    private double speedKmh;
    private double headingDeg;
    private double battery;
    private long sequence;
    private boolean linkUp = true;
    private Instant linkRestoreAt;

    FieldUnit(TeamDto team) {
        this.code = team.code();
        this.type = team.type();
        this.base = team.base();
        this.status = team.status();
        this.position = team.position();
        this.assignmentId = team.activeAssignmentId();
        this.incidentCode = team.activeIncidentCode();
        this.battery = ThreadLocalRandom.current().nextDouble(72, 100);
        // Resume the mission found in the server state (e.g. after a simulator restart).
        if (status == TeamStatus.EN_ROUTE && team.activeIncidentLocation() != null) {
            destination = team.activeIncidentLocation();
        } else if (status == TeamStatus.RETURNING) {
            destination = base;
        }
    }

    String code() {
        return code;
    }

    static double cruiseSpeedKmh(TeamType type) {
        return switch (type) {
            case FIRE_BRIGADE, SEARCH_RESCUE -> 45;
            case AMBULANCE -> 55;
            case POLICE -> 60;
            case HAZMAT_UNIT -> 40;
        };
    }

    /** Handles an order from the dispatch queue; returns the reports to send back. */
    synchronized List<FieldReport> onOrder(DispatchOrder order) {
        List<FieldReport> reports = new ArrayList<>();
        switch (order.type()) {
            case DISPATCH -> {
                status = TeamStatus.EN_ROUTE;
                destination = order.destination();
                assignmentId = order.assignmentId();
                incidentCode = order.incidentCode();
                reports.add(report(FieldReport.ReportType.ORDER_ACKNOWLEDGED, "Order received, en route"));
            }
            case RECALL -> {
                if (assignmentId == null || assignmentId == order.assignmentId()) {
                    status = TeamStatus.RETURNING;
                    destination = base;
                    assignmentId = null;
                    incidentCode = null;
                }
            }
        }
        return reports;
    }

    /** Operator decision broadcast by the server (fleet management). */
    synchronized void syncServiceStatus(TeamStatus serverStatus) {
        boolean idle = status == TeamStatus.AVAILABLE || status == TeamStatus.OUT_OF_SERVICE;
        if (idle && (serverStatus == TeamStatus.OUT_OF_SERVICE || serverStatus == TeamStatus.AVAILABLE)) {
            status = serverStatus;
        }
    }

    /** Advances the simulation by {@code seconds} of real time, accelerated by {@code speedFactor}. */
    synchronized List<FieldReport> tick(double seconds, double speedFactor) {
        List<FieldReport> reports = new ArrayList<>();
        if (linkRestoreAt != null && Instant.now().isAfter(linkRestoreAt)) {
            linkUp = true;
            linkRestoreAt = null;
        }
        if (destination == null || (status != TeamStatus.EN_ROUTE && status != TeamStatus.RETURNING)) {
            speedKmh = 0;
            battery = Math.min(100, battery + (status == TeamStatus.AVAILABLE ? 0.05 : 0));
            return reports;
        }
        speedKmh = cruiseSpeedKmh(type) * ThreadLocalRandom.current().nextDouble(0.85, 1.1);
        double stepKm = speedKmh * speedFactor * seconds / 3600.0;
        headingDeg = GeoMath.bearingDeg(position, destination);
        position = GeoMath.moveTowards(position, destination, stepKm);
        battery = Math.max(5, battery - 0.02 * seconds);
        if (GeoMath.haversineKm(position, destination) <= ARRIVAL_THRESHOLD_KM) {
            position = destination;
            destination = null;
            speedKmh = 0;
            if (status == TeamStatus.EN_ROUTE) {
                status = TeamStatus.ON_SCENE;
                reports.add(report(FieldReport.ReportType.ARRIVED_ON_SCENE, "Arrived on scene at " + incidentCode));
            } else {
                status = TeamStatus.AVAILABLE;
                reports.add(report(FieldReport.ReportType.RETURNED_TO_BASE, "Back at base"));
            }
        }
        return reports;
    }

    /**
     * Next heartbeat, or empty while the radio link is cut. The sequence number advances anyway, so the
     * server sees the gap as lost datagrams when the link comes back.
     */
    synchronized Optional<Heartbeat> nextHeartbeat(long bootId) {
        long seq = sequence++;
        if (!linkUp) {
            return Optional.empty();
        }
        return Optional.of(new Heartbeat(HeartbeatCodec.PROTOCOL_VERSION, code, bootId, seq, Instant.now(), status,
                position.latitude(), position.longitude(), round(speedKmh), round(headingDeg), (int) battery,
                assignmentId));
    }

    synchronized void cutLink(int seconds) {
        linkUp = false;
        linkRestoreAt = seconds > 0 ? Instant.now().plusSeconds(seconds) : null;
    }

    synchronized void restoreLink() {
        linkUp = true;
        linkRestoreAt = null;
    }

    synchronized String describe() {
        return String.format("%-7s %-15s %-9s %s %s", code, status, linkUp ? "link-up" : "LINK-CUT", position,
                incidentCode == null ? "" : "-> " + incidentCode);
    }

    private FieldReport report(FieldReport.ReportType type, String note) {
        return new FieldReport(type, code, assignmentId, position, Instant.now(), note);
    }

    private static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
