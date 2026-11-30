package com.resqnet.common.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.resqnet.common.model.TeamStatus;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class HeartbeatCodecTest {

    private static final String SECRET = "unit-test-telemetry-secret";
    private final HeartbeatCodec codec = new HeartbeatCodec(SECRET);

    private static Heartbeat heartbeat() {
        return new Heartbeat(HeartbeatCodec.PROTOCOL_VERSION, "AMB-01", 1_700_000_000_000L, 42, Instant.parse("2026-11-30T10:15:30Z"),
                TeamStatus.EN_ROUTE, 36.8065, 10.1815, 54.5, 120.0, 87, 7L);
    }

    @Test
    void roundTripPreservesEveryField() throws Exception {
        byte[] datagram = codec.encode(heartbeat());
        assertThat(datagram.length).isLessThan(HeartbeatCodec.MAX_DATAGRAM_BYTES);
        assertThat(codec.decode(datagram, 0, datagram.length)).isEqualTo(heartbeat());
    }

    @Test
    void decodesFromAnOffsetInsideALargerBuffer() throws Exception {
        byte[] datagram = codec.encode(heartbeat());
        byte[] buffer = new byte[2048];
        System.arraycopy(datagram, 0, buffer, 100, datagram.length);
        assertThat(codec.decode(buffer, 100, datagram.length).teamCode()).isEqualTo("AMB-01");
    }

    @Test
    void tamperedPayloadIsRejected() {
        byte[] datagram = codec.encode(heartbeat());
        String text = new String(datagram, StandardCharsets.UTF_8).replace("\"AMB-01\"", "\"AMB-02\"");
        byte[] forged = text.getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> codec.decode(forged, 0, forged.length))
                .isInstanceOf(TelemetryException.class)
                .extracting(e -> ((TelemetryException) e).reason())
                .isEqualTo(TelemetryException.Reason.BAD_SIGNATURE);
    }

    @Test
    void datagramSignedWithAnotherSecretIsRejected() {
        byte[] datagram = new HeartbeatCodec("attacker-guessed-secret").encode(heartbeat());
        assertThatThrownBy(() -> codec.decode(datagram, 0, datagram.length))
                .extracting(e -> ((TelemetryException) e).reason())
                .isEqualTo(TelemetryException.Reason.BAD_SIGNATURE);
    }

    @Test
    void validlySignedButOutOfRangeContentIsRejected() {
        Heartbeat absurd = new Heartbeat(1, "AMB-01", 1L, 1, Instant.now(), TeamStatus.AVAILABLE,
                123.0, 10.0, 10, 0, 50, null);
        byte[] datagram = codec.encode(absurd);
        assertThatThrownBy(() -> codec.decode(datagram, 0, datagram.length))
                .extracting(e -> ((TelemetryException) e).reason())
                .isEqualTo(TelemetryException.Reason.INVALID_CONTENT);
    }

    @Test
    void garbageAndOversizedDatagramsAreRejected() {
        byte[] garbage = "hello".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> codec.decode(garbage, 0, garbage.length))
                .extracting(e -> ((TelemetryException) e).reason())
                .isEqualTo(TelemetryException.Reason.MALFORMED);
        byte[] huge = new byte[HeartbeatCodec.MAX_DATAGRAM_BYTES + 1];
        assertThatThrownBy(() -> codec.decode(huge, 0, huge.length))
                .extracting(e -> ((TelemetryException) e).reason())
                .isEqualTo(TelemetryException.Reason.TOO_LARGE);
    }

    @Test
    void weakSecretsAreRefused() {
        assertThatThrownBy(() -> new HeartbeatCodec("short")).isInstanceOf(IllegalArgumentException.class);
    }
}
