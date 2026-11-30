package com.resqnet.server.distributed.udp;

import static org.assertj.core.api.Assertions.assertThat;

import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.common.telemetry.Heartbeat;
import com.resqnet.common.telemetry.HeartbeatCodec;
import com.resqnet.server.application.TelemetryListener;
import com.resqnet.server.monitoring.Metrics;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Real UDP datagrams over the loopback interface, including timeout-based failure detection. */
class HeartbeatReceiverIT {

    private static final String SECRET = "integration-test-secret";
    private final Metrics metrics = new Metrics();
    private final List<String> lost = new CopyOnWriteArrayList<>();
    private AgentLinkRegistry registry;
    private HeartbeatReceiver receiver;
    private DatagramSocket sender;

    @BeforeEach
    void start() throws Exception {
        TelemetryListener listener = new TelemetryListener() {
            @Override
            public void onHeartbeat(Heartbeat heartbeat, Instant receivedAt) {
            }

            @Override
            public void onLinkUp(String teamCode, LinkStatus previous, Instant at) {
            }

            @Override
            public void onLinkLost(String teamCode, Instant lastSeen, Duration silence) {
                lost.add(teamCode);
            }
        };
        registry = new AgentLinkRegistry(listener, metrics, Clock.systemUTC(), Duration.ofMillis(600));
        registry.registerUnits(List.of("AMB-02"));
        receiver = new HeartbeatReceiver(0, new HeartbeatCodec(SECRET), registry);
        receiver.start(Duration.ofMillis(100));
        sender = new DatagramSocket();
    }

    @AfterEach
    void stop() {
        sender.close();
        receiver.close();
    }

    private void send(HeartbeatCodec codec, long sequence) throws Exception {
        byte[] data = codec.encode(new Heartbeat(1, "AMB-02", 1, sequence, Instant.now(), TeamStatus.EN_ROUTE,
                36.81, 10.17, 52.0, 90.0, 80, 7L));
        sender.send(new DatagramPacket(data, data.length, InetAddress.getLoopbackAddress(), receiver.port()));
    }

    @Test
    void authenticHeartbeatsKeepTheLinkOnlineAndSilenceIsDetected() throws Exception {
        HeartbeatCodec codec = new HeartbeatCodec(SECRET);
        for (int seq = 0; seq < 3; seq++) {
            send(codec, seq);
            Thread.sleep(150);
        }
        await(() -> registry.statusOf("AMB-02") == LinkStatus.ONLINE);
        assertThat(metrics.udpAccepted.sum()).isEqualTo(3);

        // the unit stops transmitting (simulated radio failure)
        await(() -> registry.statusOf("AMB-02") == LinkStatus.LOST);
        assertThat(lost).containsExactly("AMB-02");

        send(codec, 10);
        await(() -> registry.statusOf("AMB-02") == LinkStatus.ONLINE);
        assertThat(registry.stats().packetsMissed()).as("sequence 3..9 never arrived").isEqualTo(7);
    }

    @Test
    void forgedDatagramsAreRejectedWithoutAffectingTheLink() throws Exception {
        send(new HeartbeatCodec("wrong-secret-from-attacker"), 0);
        byte[] garbage = "not a heartbeat".getBytes();
        sender.send(new DatagramPacket(garbage, garbage.length, InetAddress.getLoopbackAddress(), receiver.port()));
        await(() -> metrics.udpRejected.sum() == 2);
        assertThat(registry.statusOf("AMB-02")).isEqualTo(LinkStatus.UNKNOWN);
        assertThat(registry.rejectionsByReason()).containsEntry("BAD_SIGNATURE", 1L).containsEntry("MALFORMED", 1L);
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5_000;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("condition not met within 5 s");
            }
            Thread.sleep(25);
        }
    }
}
