package com.resqnet.common.dto;

import com.resqnet.common.model.OperatorRole;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/** Result of a successful login. The token must be passed to every subsequent remote call. */
public record OperatorSession(String token, String username, String displayName, OperatorRole role,
                              CenterDto center, Instant issuedAt, Instant expiresAt) implements Serializable {

    public OperatorSession {
        Objects.requireNonNull(token, "token");
        Objects.requireNonNull(username, "username");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(center, "center");
    }

    /** Never print the bearer token in logs. */
    @Override
    public String toString() {
        return "OperatorSession[" + username + "@" + center.code() + ", role=" + role + ", expiresAt=" + expiresAt + "]";
    }
}
