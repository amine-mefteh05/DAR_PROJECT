package com.resqnet.common.error;

/**
 * Base checked exception of the RESQNET remote API. Declared by every RMI operation next to
 * {@link java.rmi.RemoteException}, so clients can distinguish business failures (validation,
 * conflicts, permissions) from communication failures.
 */
public class ResqnetException extends Exception {

    private static final long serialVersionUID = 1L;

    private final ErrorCode code;

    public ResqnetException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }

    public enum ErrorCode {
        VALIDATION,
        NOT_FOUND,
        CONFLICT,
        AUTHENTICATION,
        ACCESS_DENIED,
        SERVICE_UNAVAILABLE,
        INTERNAL
    }
}
