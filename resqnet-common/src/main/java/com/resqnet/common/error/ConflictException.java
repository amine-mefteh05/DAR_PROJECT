package com.resqnet.common.error;

/** The operation conflicts with the current state, e.g. a team already engaged on another mission. */
public class ConflictException extends ResqnetException {

    private static final long serialVersionUID = 1L;

    public ConflictException(String message) {
        super(ErrorCode.CONFLICT, message);
    }
}
