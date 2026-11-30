package com.resqnet.common.error;

/** Invalid input: missing field, out-of-range value, illegal state transition. */
public class ValidationException extends ResqnetException {

    private static final long serialVersionUID = 1L;

    public ValidationException(String message) {
        super(ErrorCode.VALIDATION, message);
    }
}
