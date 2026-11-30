package com.resqnet.common.dto;

import com.resqnet.common.model.EventLevel;
import java.io.Serializable;
import java.time.Instant;

/**
 * Persisted operational / technical event. {@code source} names the subsystem that produced it
 * (RMI, JMS, UDP, CORBA, DATABASE, SERVER, OPERATOR, SIMULATION).
 */
public record SystemEventDto(long id, Instant at, EventLevel level, String source, String type, String message,
                             String centerCode, String refCode) implements Serializable {
}
