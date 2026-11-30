package com.resqnet.server.distributed.udp;

import static org.assertj.core.api.Assertions.assertThat;

import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.common.telemetry.Heartbeat;
import com.resqnet.server.application.TelemetryListener;
import com.resqnet.server.distributed.udp.AgentLinkRegistry.Verdict;
import com.resqnet.server.monitoring.Metrics;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

/** Heartbeat supervision logic with a controllable clock (deterministic, no sleeping). */
class AgentLinkRegistryTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(8);

    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-30T10:00:00Z"));
    private final RecordingListener listener = new RecordingListener();
    private final AgentLinkRegistry registry = new AgentLinkRegistry(listener, new Metrics(), clock, TIMEOUT);

    AgentLinkRegistryTest() {
        registry.registerUnits(List.of("AMB-02", "FIR-01"));
    }

    private Heartbeat hb(String code, long boot, long seq) {
        return new Heartbeat(1, code, boot, seq, clock.instant(), TeamStatus.AVAILABLE, 36.8, 10.18, 0, 0, 90, null);
    }

    @Test
    void firstHeartbeatBringsTheLinkOnline() {
        assertThat(registry.statusOf("AMB-02")).isEqualTo(LinkStatus.UNKNOWN);
        assertThat(registry.accept(hb("AMB-02", 1, 0))).isEqualTo(Verdict.ACCEPTED);
        assertThat(registry.statusOf("AMB-02")).isEqualTo(LinkStatus.ONLINE);
        assertThat(listener.events).containsExactly("UP AMB-02 from UNKNOWN", "HB AMB-02");
    }

    @Test
    void silenceLongerThanTheTimeoutIsDetectedAndRecoveryIsReported() {
        registry.accept(hb("AMB-02", 1, 0));
        clock.advance(Duration.ofSeconds(7));
        registry.supervise();
        assertThat(registry.statusOf("AMB-02")).as("within the timeout").isEqualTo(LinkStatus.ONLINE);

        clock.advance(Duration.ofSeconds(2));
        registry.supervise();
        registry.supervise(); // reported once only
        assertThat(registry.statusOf("AMB-02")).isEqualTo(LinkStatus.LOST);
        assertThat(listener.events).filteredOn(e -> e.startsWith("LOST")).containsExactly("LOST AMB-02 after 9 s");

        registry.accept(hb("AMB-02", 1, 5));
        assertThat(registry.statusOf("AMB-02")).isEqualTo(LinkStatus.ONLINE);
        assertThat(listener.events).contains("UP AMB-02 from LOST");
        assertThat(registry.links()).filteredOn(l -> l.teamCode().equals("AMB-02"))
                .singleElement().satisfies(l -> {
                    assertThat(l.packetsReceived()).isEqualTo(2);
                    assertThat(l.packetsMissed()).as("sequence gap 1..4").isEqualTo(4);
                });
    }

    @Test
    void replayedOrStalePacketsAreRejected() {
        registry.accept(hb("FIR-01", 10, 7));
        assertThat(registry.accept(hb("FIR-01", 10, 7))).isEqualTo(Verdict.REPLAYED);
        assertThat(registry.accept(hb("FIR-01", 10, 3))).isEqualTo(Verdict.REPLAYED);
        assertThat(registry.accept(hb("FIR-01", 9, 100))).as("older boot").isEqualTo(Verdict.REPLAYED);

        Heartbeat stale = new Heartbeat(1, "FIR-01", 10, 8, clock.instant().minusSeconds(300),
                TeamStatus.AVAILABLE, 36.8, 10.18, 0, 0, 90, null);
        assertThat(registry.accept(stale)).isEqualTo(Verdict.STALE);
        assertThat(registry.accept(hb("ZZZ-99", 1, 0))).isEqualTo(Verdict.UNKNOWN_UNIT);
        assertThat(registry.rejectionsByReason()).containsEntry("REPLAYED", 3L).containsEntry("STALE", 1L);
    }

    @Test
    void restartedUnitStartsANewSequence() {
        registry.accept(hb("FIR-01", 10, 500));
        assertThat(registry.accept(hb("FIR-01", 11, 0))).as("new boot id resets sequencing").isEqualTo(Verdict.ACCEPTED);
    }

    private static final class RecordingListener implements TelemetryListener {
        final List<String> events = new CopyOnWriteArrayList<>();

        @Override
        public void onHeartbeat(Heartbeat heartbeat, Instant receivedAt) {
            events.add("HB " + heartbeat.teamCode());
        }

        @Override
        public void onLinkUp(String teamCode, LinkStatus previous, Instant at) {
            events.add("UP " + teamCode + " from " + previous);
        }

        @Override
        public void onLinkLost(String teamCode, Instant lastSeen, Duration silence) {
            events.add("LOST " + teamCode + " after " + silence.toSeconds() + " s");
        }
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
