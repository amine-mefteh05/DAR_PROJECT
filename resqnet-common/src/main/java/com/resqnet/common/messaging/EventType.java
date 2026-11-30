package com.resqnet.common.messaging;

import com.resqnet.common.dto.AssignmentDto;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.MutualAidDto;
import com.resqnet.common.dto.ServiceHealth;
import com.resqnet.common.dto.SystemEventDto;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.jndi.JmsNames;

/**
 * Live events published by the coordination server. Each type is bound to one topic (logical JNDI name),
 * a payload class, and a delivery mode: high-frequency telemetry and pulses are NON_PERSISTENT with a
 * short time-to-live, operational events are PERSISTENT.
 */
public enum EventType {
    INCIDENT_CREATED(JmsNames.TOPIC_INCIDENTS, IncidentDto.class, true),
    INCIDENT_UPDATED(JmsNames.TOPIC_INCIDENTS, IncidentDto.class, true),
    TEAM_CREATED(JmsNames.TOPIC_TEAMS, TeamDto.class, true),
    TEAM_UPDATED(JmsNames.TOPIC_TEAMS, TeamDto.class, true),
    TEAM_TELEMETRY(JmsNames.TOPIC_TEAMS, TelemetryUpdate.class, false),
    ASSIGNMENT_CREATED(JmsNames.TOPIC_ASSIGNMENTS, AssignmentDto.class, true),
    ASSIGNMENT_UPDATED(JmsNames.TOPIC_ASSIGNMENTS, AssignmentDto.class, true),
    ALERT(JmsNames.TOPIC_ALERTS, SystemEventDto.class, true),
    MUTUAL_AID_REQUESTED(JmsNames.TOPIC_COORDINATION, MutualAidDto.class, true),
    MUTUAL_AID_UPDATED(JmsNames.TOPIC_COORDINATION, MutualAidDto.class, true),
    PRIORITIES_UPDATED(JmsNames.TOPIC_SYSTEM, PriorityList.class, true),
    SERVICE_HEALTH(JmsNames.TOPIC_SYSTEM, ServiceHealth.class, true),
    SERVER_PULSE(JmsNames.TOPIC_SYSTEM, ServerPulse.class, false);

    private final String destination;
    private final Class<?> payloadType;
    private final boolean persistent;

    EventType(String destination, Class<?> payloadType, boolean persistent) {
        this.destination = destination;
        this.payloadType = payloadType;
        this.persistent = persistent;
    }

    /** Logical JNDI name of the topic carrying this event type. */
    public String destination() {
        return destination;
    }

    public Class<?> payloadType() {
        return payloadType;
    }

    public boolean persistent() {
        return persistent;
    }
}
