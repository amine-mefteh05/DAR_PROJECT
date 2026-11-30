package com.resqnet.common.dto;

import java.io.Serializable;
import java.time.Instant;

/** Public information returned before authentication (connectivity test on the login screen). */
public record ServerInfo(String product, String version, Instant serverTime, Instant startedAt,
                         String javaVersion) implements Serializable {
}
