package com.resqnet.server.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.resqnet.common.dto.AllocationAdvice;
import com.resqnet.common.dto.AssignmentDto;
import com.resqnet.common.dto.IncidentDetails;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.MutualAidDto;
import com.resqnet.common.dto.NewIncidentRequest;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.error.AccessDeniedException;
import com.resqnet.common.error.ConflictException;
import com.resqnet.common.error.ServiceUnavailableException;
import com.resqnet.common.error.ValidationException;
import com.resqnet.common.messaging.DispatchOrder;
import com.resqnet.common.messaging.EventType;
import com.resqnet.common.messaging.FieldReport;
import com.resqnet.common.model.AssignmentStatus;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.MutualAidStatus;
import com.resqnet.common.model.Severity;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.server.application.SessionRegistry.Session;
import com.resqnet.server.support.TestHarness;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** End-to-end business scenarios on a real PostgreSQL database. */
class IncidentLifecycleIT {

    private TestHarness h;

    @BeforeEach
    void setUp() throws Exception {
        h = new TestHarness();
    }

    @AfterEach
    void tearDown() {
        h.close();
    }

    @Test
    void fullMissionLifecycleIsPersistedAuditedAndBroadcast() throws Exception {
        Session tunis = h.login("tunis.dispatch");
        h.setOnline("FIR-01");

        IncidentDto incident = h.incidents.report(tunis, TestHarness.fireInBardo());
        assertThat(incident.code()).matches("INC-\\d{4}-0107");
        assertThat(incident.status()).isEqualTo(IncidentStatus.REPORTED);
        assertThat(incident.centerCode()).isEqualTo("TUN");
        assertThat(h.publisher.eventsOfType(EventType.INCIDENT_CREATED)).hasSize(1);

        AllocationAdvice advice = h.allocation.recommend(tunis, incident.code(), 3);
        assertThat(advice.recommendations()).extracting(r -> r.teamCode()).contains("FIR-01");

        AssignmentDto assignment = h.allocation.dispatch(tunis, incident.code(), "FIR-01");
        assertThat(assignment.status()).isEqualTo(AssignmentStatus.DISPATCHED);
        assertThat(assignment.engineScore()).as("engine advice recorded for audit").isNotNull();
        assertThat(h.teams.get("FIR-01").status()).isEqualTo(TeamStatus.EN_ROUTE);
        assertThat(h.incidents.details(incident.code()).incident().status()).isEqualTo(IncidentStatus.DISPATCHED);
        DispatchOrder order = h.publisher.ordersFor("FIR-01").get(0);
        assertThat(order.type()).isEqualTo(DispatchOrder.OrderType.DISPATCH);
        assertThat(order.destination()).isEqualTo(incident.location());

        FieldReport arrived = new FieldReport(FieldReport.ReportType.ARRIVED_ON_SCENE, "FIR-01", assignment.id(),
                incident.location(), Instant.now(), null);
        h.teams.handleFieldReport(arrived);
        h.teams.handleFieldReport(arrived); // duplicate delivery must be harmless (idempotent)
        assertThat(h.incidents.details(incident.code()).incident().status()).isEqualTo(IncidentStatus.ON_SCENE);
        assertThat(h.teams.get("FIR-01").status()).isEqualTo(TeamStatus.ON_SCENE);

        h.incidents.changeStatus(tunis, incident.code(), IncidentStatus.RESOLVED, "Fire extinguished");
        IncidentDetails details = h.incidents.details(incident.code());
        assertThat(details.incident().status()).isEqualTo(IncidentStatus.RESOLVED);
        assertThat(details.incident().resolvedAt()).isNotNull();
        assertThat(details.assignments()).singleElement()
                .satisfies(a -> assertThat(a.status()).isEqualTo(AssignmentStatus.COMPLETED));
        assertThat(h.teams.get("FIR-01").status()).isEqualTo(TeamStatus.RETURNING);
        assertThat(h.publisher.ordersFor("FIR-01")).extracting(DispatchOrder::type)
                .containsExactly(DispatchOrder.OrderType.DISPATCH, DispatchOrder.OrderType.RECALL);

        h.teams.handleFieldReport(new FieldReport(FieldReport.ReportType.RETURNED_TO_BASE, "FIR-01",
                assignment.id(), null, Instant.now(), null));
        TeamDto back = h.teams.get("FIR-01");
        assertThat(back.status()).isEqualTo(TeamStatus.AVAILABLE);
        assertThat(back.position()).isEqualTo(back.base());

        assertThat(details.history()).extracting(e -> e.action())
                .containsSubsequence("REPORTED", "TEAM_DISPATCHED", "TEAM_ON_SCENE", "TEAM_RELEASED", "STATUS_CHANGED");
    }

    @Test
    void javaBackendRejectsDispatchesThatTheEngineCannotJudge() throws Exception {
        Session tunis = h.login("tunis.dispatch");
        IncidentDto incident = h.incidents.report(tunis, TestHarness.fireInBardo());

        // FIR-02 never sent a heartbeat: no radio link, the order could not be delivered
        assertThatThrownBy(() -> h.allocation.dispatch(tunis, incident.code(), "FIR-02"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("unreachable");

        // POL-02 belongs to the Ariana center: Tunis must go through a mutual-aid request
        h.setOnline("POL-02");
        assertThatThrownBy(() -> h.allocation.dispatch(tunis, incident.code(), "POL-02"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("mutual-aid");

        // FIR-03 is already on scene at another incident (demo scenario)
        h.setOnline("FIR-03");
        assertThatThrownBy(() -> h.allocation.dispatch(tunis, incident.code(), "FIR-03"))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void centersCannotModifyIncidentsOfOtherCenters() throws Exception {
        Session ariana = h.login("ariana.dispatch");
        String tunisIncident = h.incidents.report(h.login("tunis.dispatch"), TestHarness.fireInBardo()).code();
        assertThatThrownBy(() -> h.incidents.changeStatus(ariana, tunisIncident, IncidentStatus.CANCELLED, null))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void invalidReportsAndIllegalTransitionsAreRejected() throws Exception {
        Session tunis = h.login("tunis.dispatch");
        NewIncidentRequest noTitle = new NewIncidentRequest(" ", IncidentCategory.FLOOD, Severity.LOW, null, null,
                new GeoPoint(36.8, 10.18), 0);
        NewIncidentRequest outOfArea = new NewIncidentRequest("Flood in Paris", IncidentCategory.FLOOD, Severity.LOW,
                null, null, new GeoPoint(48.85, 2.35), 0);
        assertThatThrownBy(() -> h.incidents.report(tunis, noTitle)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> h.incidents.report(tunis, outOfArea))
                .isInstanceOf(ValidationException.class).hasMessageContaining("operational area");

        IncidentDto incident = h.incidents.report(tunis, TestHarness.fireInBardo());
        assertThatThrownBy(() -> h.incidents.changeStatus(tunis, incident.code(), IncidentStatus.CLOSED, null))
                .isInstanceOf(ValidationException.class).hasMessageContaining("Cannot change");
    }

    @Test
    void mutualAidAcceptedByTheOwningCenterDispatchesTheBorrowedTeam() throws Exception {
        Session tunis = h.login("tunis.dispatch");
        Session ariana = h.login("ariana.dispatch");
        h.setOnline("AMB-04");
        IncidentDto incident = h.incidents.report(tunis, TestHarness.fireInBardo());

        MutualAidDto request = h.coordination.request(tunis, incident.code(), "AMB-04", "Need a second ambulance");
        assertThat(request.status()).isEqualTo(MutualAidStatus.PENDING);
        assertThat(request.targetCenter()).isEqualTo("ARI");
        assertThatThrownBy(() -> h.coordination.respond(tunis, request.id(), true, null))
                .as("only the team's center can answer").isInstanceOf(AccessDeniedException.class);

        MutualAidDto accepted = h.coordination.respond(ariana, request.id(), true, "On our way");
        assertThat(accepted.status()).isEqualTo(MutualAidStatus.ACCEPTED);
        assertThat(accepted.assignmentId()).isNotNull();
        assertThat(h.allocation.activeAssignments()).anySatisfy(a -> {
            assertThat(a.teamCode()).isEqualTo("AMB-04");
            assertThat(a.mutualAid()).isTrue();
            assertThat(a.assigningCenterCode()).isEqualTo("TUN");
        });
        assertThat(h.publisher.eventsOfType(EventType.MUTUAL_AID_UPDATED)).isNotEmpty();
    }

    @Test
    void engineOutageIsReportedAndManualDispatchStillWorks() throws Exception {
        Session tunis = h.login("tunis.dispatch");
        h.setOnline("AMB-01");
        IncidentDto incident = h.incidents.report(tunis, TestHarness.fireInBardo());
        h.engine.available = false;

        assertThatThrownBy(() -> h.allocation.recommend(tunis, incident.code(), 3))
                .isInstanceOf(ServiceUnavailableException.class);
        AssignmentDto manual = h.allocation.dispatch(tunis, incident.code(), "AMB-01");
        assertThat(manual.engineScore()).as("manual dispatch has no engine score").isNull();
    }

    @Test
    void cancellingTheLastAssignmentPutsTheIncidentBackInTheQueue() throws Exception {
        Session tunis = h.login("tunis.dispatch");
        h.setOnline("FIR-01");
        IncidentDto incident = h.incidents.report(tunis, TestHarness.fireInBardo());
        AssignmentDto assignment = h.allocation.dispatch(tunis, incident.code(), "FIR-01");

        h.allocation.cancel(tunis, assignment.id(), "Wrong address");
        assertThat(h.incidents.details(incident.code()).incident().status()).isEqualTo(IncidentStatus.REPORTED);
        assertThat(h.teams.get("FIR-01").status()).isEqualTo(TeamStatus.RETURNING);
        assertThatThrownBy(() -> h.allocation.cancel(tunis, assignment.id(), null))
                .isInstanceOf(ConflictException.class);
    }
}
