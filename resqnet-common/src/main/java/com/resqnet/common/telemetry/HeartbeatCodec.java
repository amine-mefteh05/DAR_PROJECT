package com.resqnet.common.telemetry;

import com.resqnet.common.messaging.JsonCodec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Wire format of a heartbeat datagram:
 * <pre>
 *   {"protocolVersion":1,"teamCode":"AMB-01","sequence":42,...}\n&lt;base64url(HMAC-SHA256(secret, json))&gt;
 * </pre>
 * The HMAC authenticates the sender (shared secret) and protects integrity: forged or altered
 * datagrams are rejected before parsing. Thread-safe.
 */
public final class HeartbeatCodec {

    public static final int PROTOCOL_VERSION = 1;
    /** Datagrams are tiny (~250 bytes); anything larger is rejected without processing. */
    public static final int MAX_DATAGRAM_BYTES = 1024;
    private static final String ALGORITHM = "HmacSHA256";
    private static final byte SEPARATOR = '\n';

    private final ThreadLocal<Mac> mac;

    public HeartbeatCodec(String sharedSecret) {
        if (sharedSecret == null || sharedSecret.length() < 12) {
            throw new IllegalArgumentException("The telemetry secret must contain at least 12 characters");
        }
        SecretKeySpec key = new SecretKeySpec(sharedSecret.getBytes(StandardCharsets.UTF_8), ALGORITHM);
        this.mac = ThreadLocal.withInitial(() -> {
            try {
                Mac m = Mac.getInstance(ALGORITHM);
                m.init(key);
                return m;
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException("HMAC-SHA256 unavailable", e);
            }
        });
    }

    public byte[] encode(Heartbeat heartbeat) {
        byte[] json = JsonCodec.toJsonBytes(heartbeat);
        byte[] signature = sign(json);
        byte[] datagram = Arrays.copyOf(json, json.length + 1 + signature.length);
        datagram[json.length] = SEPARATOR;
        System.arraycopy(signature, 0, datagram, json.length + 1, signature.length);
        return datagram;
    }

    public Heartbeat decode(byte[] data, int offset, int length) throws TelemetryException {
        if (length > MAX_DATAGRAM_BYTES) {
            throw new TelemetryException(TelemetryException.Reason.TOO_LARGE, "Datagram of " + length + " bytes");
        }
        int separator = -1;
        for (int i = offset + length - 1; i >= offset; i--) {
            if (data[i] == SEPARATOR) {
                separator = i;
                break;
            }
        }
        if (separator <= offset) {
            throw new TelemetryException(TelemetryException.Reason.MALFORMED, "Missing signature separator");
        }
        byte[] json = Arrays.copyOfRange(data, offset, separator);
        byte[] received = Arrays.copyOfRange(data, separator + 1, offset + length);
        if (!MessageDigest.isEqual(sign(json), received)) { // constant-time comparison
            throw new TelemetryException(TelemetryException.Reason.BAD_SIGNATURE, "HMAC verification failed");
        }
        Heartbeat heartbeat;
        try {
            heartbeat = JsonCodec.fromJson(json, Heartbeat.class);
        } catch (IllegalArgumentException e) {
            throw new TelemetryException(TelemetryException.Reason.MALFORMED, "Unreadable heartbeat payload");
        }
        if (heartbeat.protocolVersion() != PROTOCOL_VERSION) {
            throw new TelemetryException(TelemetryException.Reason.UNSUPPORTED_VERSION,
                    "Protocol version " + heartbeat.protocolVersion());
        }
        validate(heartbeat);
        return heartbeat;
    }

    private static void validate(Heartbeat hb) throws TelemetryException {
        boolean valid = hb.teamCode() != null && hb.teamCode().matches("[A-Z]{2,5}-[0-9]{2,3}")
                && hb.sequence() >= 0 && hb.sentAt() != null && hb.status() != null
                && Double.isFinite(hb.latitude()) && Math.abs(hb.latitude()) <= 90
                && Double.isFinite(hb.longitude()) && Math.abs(hb.longitude()) <= 180
                && hb.batteryPercent() >= 0 && hb.batteryPercent() <= 100
                && Double.isFinite(hb.speedKmh()) && hb.speedKmh() >= 0;
        if (!valid) {
            throw new TelemetryException(TelemetryException.Reason.INVALID_CONTENT, "Heartbeat fields out of range");
        }
    }

    private byte[] sign(byte[] payload) {
        return Base64.getUrlEncoder().withoutPadding().encode(mac.get().doFinal(payload));
    }
}
