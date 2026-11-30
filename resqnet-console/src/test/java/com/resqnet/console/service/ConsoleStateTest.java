package com.resqnet.console.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.resqnet.common.dto.AssignmentDto;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.SystemEventDto;
import com.resqnet.common.messaging.EventType;
import com.resqnet.common.messaging.LiveEvent;
import com.resqnet.common.model.AssignmentStatus;
import com.resqnet.common.model.EventLevel;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.Severity;
import com.resqnet.common.model.TeamType;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Consistency rules of the console's operational picture. JMS events and RMI snapshots reach the console in
 * any order; it must never roll back to older data. Runs on the JavaFX thread without opening any window.
 */
class ConsoleStateTest {

    private static final Instant T0 = Instant.parse("2026-11-30T09:00:00Z");

    private ConsoleState state;

    @BeforeAll
    static void startToolkit() throws InterruptedException {
        CountDownLatch ready = new CountDownLatch(1);
        try {
            Platform.startup(ready::countDown);
        } catch (IllegalStateException alreadyStarted) {
            ready.countDown();
        } catch (RuntimeException | LinkageError unavailable) {
            Assumptions.abort("JavaFX toolkit unavailable (no display?): " + unavailable);
        }
        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
    }

    @BeforeEach
    void newState() throws Exception {
        state = onFx(() -> new ConsoleState(new Backend("localhost", 1099))); // never connected: no RMI call
    }

    @Test
    void staleIncidentEventDoesNotOverwriteNewerVersion() throws Exception {
        state.onLiveEvent(event(EventType.INCIDENT_UPDATED, incident("INC-2026-0107", IncidentStatus.ON_SCENE, 3)));
        state.onLiveEvent(event(EventType.INCIDENT_UPDATED, incident("INC-2026-0107", IncidentStatus.DISPATCHED, 2)));

        IncidentDto shown = onFx(() -> state.incident("INC-2026-0107").orElseThrow());
        assertThat(shown.version()).isEqualTo(3);
        assertThat(shown.status()).isEqualTo(IncidentStatus.ON_SCENE);
    }

    @Test
    void snapshotRequestedBeforeEventsDoesNotRollThemBack() throws Exception {
        // 1. The console requests an RMI snapshot (call in flight)...
        long epoch = onFx(state::beginSnapshot);
        // 2. ...JMS meanwhile delivers newer changes...
        state.onLiveEvent(event(EventType.INCIDENT_CREATED, incident("INC-2026-0107", IncidentStatus.DISPATCHED, 2)));
        state.onLiveEvent(event(EventType.ASSIGNMENT_CREATED, assignment(41, "INC-2026-0107", "FIR-02")));
        // 3. ...then the snapshot, read by the server before those changes, arrives.
        onFx(() -> {
            state.merge(snapshot(List.of(incident("INC-2026-0107", IncidentStatus.REPORTED, 1),
                    incident("INC-2026-0101", IncidentStatus.ON_SCENE, 7)), List.of()), epoch);
            return null;
        });

        assertThat(onFx(() -> state.incident("INC-2026-0107").orElseThrow().version())).isEqualTo(2L);
        assertThat(onFx(() -> state.incident("INC-2026-0101").isPresent())).isTrue();
        assertThat(onFx(() -> state.assignments.stream().map(AssignmentDto::id).toList())).containsExactly(41L);

        // A later safety resync that no longer lists the assignment is authoritative again.
        long next = onFx(state::beginSnapshot);
        onFx(() -> {
            state.merge(snapshot(List.of(), List.of()), next);
            return null;
        });
        assertThat(onFx(() -> state.assignments.isEmpty())).isTrue();
    }

    @Test
    void journalAlertsRaiseNotificationsButMutualAidIsNotDuplicated() throws Exception {
        // Mutual aid has its own targeted notification (coordination topic): the journal copy stays silent.
        state.onLiveEvent(event(EventType.ALERT, journal(1, EventLevel.WARNING, "MUTUAL_AID_REQUESTED",
                "ARI requested FIR-01 from TUN for INC-2026-0103", "INC-2026-0103")));
        state.onLiveEvent(event(EventType.ALERT, journal(2, EventLevel.INFO, "ASSIGNMENT_CREATED",
                "FIR-02 dispatched to INC-2026-0107", "INC-2026-0107")));
        state.onLiveEvent(event(EventType.ALERT, journal(3, EventLevel.CRITICAL, "LINK_LOST",
                "Radio link of AMB-02 lost while on a mission", "AMB-02")));

        assertThat(onFx(() -> state.journal.stream().map(SystemEventDto::id).toList())).containsExactly(3L, 2L, 1L);
        List<ConsoleState.Notice> notices = onFx(() -> List.copyOf(state.notices));
        assertThat(notices).singleElement().satisfies(n -> {
            assertThat(n.title()).isEqualTo("Radio link lost");
            assertThat(n.level()).isEqualTo(EventLevel.CRITICAL);
            assertThat(n.target()).isEqualTo("monitoring");
        });
    }

    // ------------------------------------------------------------------ helpers

    private static <T> T onFx(Callable<T> action) throws Exception {
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                result.complete(action.call());
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        });
        return result.get(5, TimeUnit.SECONDS); // runLater is FIFO: earlier events are applied first
    }

    private static LiveEvent event(EventType type, Object payload) {
        return LiveEvent.of(type, "server/test", "TUN", EventLevel.INFO, type.name(), payload);
    }

    private static IncidentDto incident(String code, IncidentStatus status, long version) {
        return new IncidentDto(version, code, "Apartment fire", IncidentCategory.FIRE, Severity.CRITICAL, status,
                null, "Le Bardo", new GeoPoint(36.809, 10.134), 6, "TUN", "tunis.dispatch", T0,
                T0.plusSeconds(version), null, List.of(), null, null, null, version);
    }

    private static AssignmentDto assignment(long id, String incidentCode, String teamCode) {
        return new AssignmentDto(id, incidentCode, "Apartment fire", teamCode, TeamType.FIRE_BRIGADE, "TUN",
                AssignmentStatus.DISPATCHED, "tunis.dispatch", "TUN", false, 73.1, null, 4.1, 7.5, T0, null, null);
    }

    private static SystemEventDto journal(long id, EventLevel level, String type, String message, String ref) {
        return new SystemEventDto(id, T0.plusSeconds(id), level, "OPERATOR", type, message, "TUN", ref);
    }

    private static ConsoleState.Snapshot snapshot(List<IncidentDto> incidents, List<AssignmentDto> assignments) {
        return new ConsoleState.Snapshot(incidents, List.of(), assignments, List.of(), List.of(), List.of());
    }
}
