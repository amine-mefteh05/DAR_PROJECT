package com.resqnet.common.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.geo.GeoMath;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import org.junit.jupiter.api.Test;

class DomainRulesTest {

    @Test
    void incidentLifecycleOnlyAllowsDocumentedManualTransitions() {
        assertThat(IncidentStatus.REPORTED.canTransitionTo(IncidentStatus.CANCELLED)).isTrue();
        assertThat(IncidentStatus.REPORTED.canTransitionTo(IncidentStatus.CLOSED)).isFalse();
        assertThat(IncidentStatus.ON_SCENE.canTransitionTo(IncidentStatus.REPORTED)).isFalse();
        assertThat(IncidentStatus.RESOLVED.canTransitionTo(IncidentStatus.CLOSED)).isTrue();
        assertThat(IncidentStatus.CLOSED.manualTransitions()).isEmpty();
        assertThat(IncidentStatus.CANCELLED.isTerminal()).isTrue();
    }

    @Test
    void onlyIdleOrReturningTeamsAreDispatchable() {
        assertThat(TeamStatus.AVAILABLE.isDispatchable()).isTrue();
        assertThat(TeamStatus.RETURNING.isDispatchable()).isTrue();
        assertThat(TeamStatus.EN_ROUTE.isDispatchable()).isFalse();
        assertThat(TeamStatus.OUT_OF_SERVICE.isDispatchable()).isFalse();
    }

    @Test
    void haversineMatchesKnownDistance() {
        GeoPoint tunis = new GeoPoint(36.8065, 10.1815);
        GeoPoint sousse = new GeoPoint(35.8256, 10.6084);
        assertThat(GeoMath.haversineKm(tunis, sousse)).isCloseTo(115.5, within(1.5));
        assertThat(GeoMath.bearingDeg(tunis, sousse)).isBetween(150.0, 165.0);
    }

    @Test
    void moveTowardsNeverOvershoots() {
        GeoPoint a = new GeoPoint(36.80, 10.10);
        GeoPoint b = new GeoPoint(36.80, 10.20);
        GeoPoint step = GeoMath.moveTowards(a, b, 1.0);
        assertThat(GeoMath.haversineKm(a, step)).isCloseTo(1.0, within(0.01));
        assertThat(GeoMath.moveTowards(a, b, 1000)).isEqualTo(b);
    }

    @Test
    void invalidCoordinatesAreRejected() {
        assertThatThrownBy(() -> new GeoPoint(91, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GeoPoint(0, Double.NaN)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void dtosSurviveJavaSerializationAsUsedByRmi() throws Exception {
        IncidentDto original = com.resqnet.common.testing.Fixtures.incident();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(original);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            assertThat(in.readObject()).isEqualTo(original);
        }
    }
}
