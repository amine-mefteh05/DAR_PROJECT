package com.resqnet.common.telemetry;

/** A datagram that cannot be accepted by the heartbeat monitor. */
public class TelemetryException extends Exception {

    private static final long serialVersionUID = 1L;

    private final Reason reason;

    public TelemetryException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    public enum Reason {
        TOO_LARGE,
        MALFORMED,
        BAD_SIGNATURE,
        UNSUPPORTED_VERSION,
        INVALID_CONTENT
    }
}
