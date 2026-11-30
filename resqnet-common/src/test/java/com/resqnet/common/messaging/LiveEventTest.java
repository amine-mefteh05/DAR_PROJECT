package com.resqnet.common.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.testing.Fixtures;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.model.EventLevel;
import org.junit.jupiter.api.Test;

class LiveEventTest {

    @Test
    void eventSurvivesJsonRoundTripWithTypedPayload() {
        LiveEvent event = LiveEvent.of(EventType.INCIDENT_UPDATED, "server/RMI", "ARI", EventLevel.WARNING,
                "INC-2026-0007 dispatched", Fixtures.incident());
        String json = JsonCodec.toJson(event);

        LiveEvent decoded = JsonCodec.fromJson(json, LiveEvent.class);
        assertThat(decoded.type()).isEqualTo(EventType.INCIDENT_UPDATED);
        assertThat(decoded.level()).isEqualTo(EventLevel.WARNING);
        assertThat(decoded.payloadAs(IncidentDto.class)).isEqualTo(Fixtures.incident());
        assertThat(json).contains("\"reportedAt\":\"2026-11-30T09:00:00Z\"");
    }

    @Test
    void payloadMustMatchTheDeclaredEventType() {
        assertThatThrownBy(() -> LiveEvent.of(EventType.TEAM_UPDATED, "x", null, EventLevel.INFO, "x", Fixtures.incident()))
                .isInstanceOf(IllegalArgumentException.class);
        LiveEvent event = LiveEvent.of(EventType.INCIDENT_CREATED, "x", null, EventLevel.INFO, "x", Fixtures.incident());
        assertThatThrownBy(() -> event.payloadAs(TeamDto.class)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void selectorsRejectInjection() {
        assertThat(MessageProps.teamSelector("AMB-01")).isEqualTo("teamCode = 'AMB-01'");
        assertThatThrownBy(() -> MessageProps.teamSelector("X' OR '1'='1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(MessageProps.centerCoordinationSelector("TUN"))
                .isEqualTo("targetCenter = 'TUN' OR requestingCenter = 'TUN'");
    }
}
