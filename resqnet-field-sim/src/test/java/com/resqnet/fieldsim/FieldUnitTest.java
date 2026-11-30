package com.resqnet.fieldsim;

import static org.assertj.core.api.Assertions.assertThat;

import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.messaging.DispatchOrder;
import com.resqnet.common.messaging.FieldReport;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.Severity;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.common.model.TeamType;
import com.resqnet.common.telemetry.Heartbeat;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FieldUnitTest {

    private static final GeoPoint BASE = new GeoPoint(36.8016, 10.1741);
    private static final GeoPoint INCIDENT = new GeoPoint(36.8092, 10.1340);

    private static FieldUnit unit() {
        return new FieldUnit(new TeamDto(1, "FIR-01", "Fire 1", TeamType.FIRE_BRIGADE, "TUN", TeamStatus.AVAILABLE,
                5, BASE, BASE, LinkStatus.ONLINE, null, null, null, null, 0, Instant.now(), 1));
    }

    private static DispatchOrder order(DispatchOrder.OrderType type, GeoPoint destination) {
        return new DispatchOrder(type, 7, "FIR-01", "INC-2026-0107", "Fire", IncidentCategory.FIRE, Severity.CRITICAL,
                destination, "go", "tester", Instant.now());
    }

    /** Simulates up to 30 minutes of accelerated driving, collecting the reports emitted. */
    private static List<FieldReport> drive(FieldUnit unit) {
        List<FieldReport> reports = new ArrayList<>();
        for (int i = 0; i < 3600 && reports.isEmpty(); i++) {
            reports.addAll(unit.tick(0.5, 8));
        }
        return reports;
    }

    @Test
    void dispatchedUnitDrivesToTheIncidentThenBackToBase() {
        FieldUnit unit = unit();
        List<FieldReport> ack = unit.onOrder(order(DispatchOrder.OrderType.DISPATCH, INCIDENT));
        assertThat(ack).extracting(FieldReport::type).containsExactly(FieldReport.ReportType.ORDER_ACKNOWLEDGED);

        List<FieldReport> arrival = drive(unit);
        assertThat(arrival).singleElement().satisfies(r -> {
            assertThat(r.type()).isEqualTo(FieldReport.ReportType.ARRIVED_ON_SCENE);
            assertThat(r.assignmentId()).isEqualTo(7L);
            assertThat(r.position()).isEqualTo(INCIDENT);
        });
        assertThat(unit.nextHeartbeat(1).orElseThrow().status()).isEqualTo(TeamStatus.ON_SCENE);

        unit.onOrder(order(DispatchOrder.OrderType.RECALL, BASE));
        assertThat(drive(unit)).extracting(FieldReport::type).containsExactly(FieldReport.ReportType.RETURNED_TO_BASE);
        Heartbeat back = unit.nextHeartbeat(1).orElseThrow();
        assertThat(back.status()).isEqualTo(TeamStatus.AVAILABLE);
        assertThat(new GeoPoint(back.latitude(), back.longitude())).isEqualTo(BASE);
    }

    @Test
    void cutRadioLinkSuppressesHeartbeatsButKeepsCountingSequenceNumbers() {
        FieldUnit unit = unit();
        assertThat(unit.nextHeartbeat(1).orElseThrow().sequence()).isZero();
        unit.cutLink(0);
        assertThat(unit.nextHeartbeat(1)).isEmpty();
        assertThat(unit.nextHeartbeat(1)).isEmpty();
        unit.restoreLink();
        assertThat(unit.nextHeartbeat(1).orElseThrow().sequence()).as("gap visible to the server").isEqualTo(3);
    }
}
