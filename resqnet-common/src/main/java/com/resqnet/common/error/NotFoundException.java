package com.resqnet.common.error;

/** The referenced incident, team, center or request does not exist. */
public class NotFoundException extends ResqnetException {

    private static final long serialVersionUID = 1L;

    public NotFoundException(String message) {
        super(ErrorCode.NOT_FOUND, message);
    }
}
