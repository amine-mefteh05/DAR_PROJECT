package com.resqnet.common.error;

/** A required distributed service (decision engine, broker, database) is unreachable. */
public class ServiceUnavailableException extends ResqnetException {

    private static final long serialVersionUID = 1L;

    public ServiceUnavailableException(String message) {
        super(ErrorCode.SERVICE_UNAVAILABLE, message);
    }
}
