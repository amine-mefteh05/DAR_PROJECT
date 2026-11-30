package com.resqnet.common.error;

/** Invalid credentials or expired session. */
public class AuthenticationException extends ResqnetException {

    private static final long serialVersionUID = 1L;

    public AuthenticationException(String message) {
        super(ErrorCode.AUTHENTICATION, message);
    }
}
