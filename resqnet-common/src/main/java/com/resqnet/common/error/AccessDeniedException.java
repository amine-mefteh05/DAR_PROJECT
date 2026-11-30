package com.resqnet.common.error;

/** The operator role does not allow this operation. */
public class AccessDeniedException extends ResqnetException {

    private static final long serialVersionUID = 1L;

    public AccessDeniedException(String message) {
        super(ErrorCode.ACCESS_DENIED, message);
    }
}
