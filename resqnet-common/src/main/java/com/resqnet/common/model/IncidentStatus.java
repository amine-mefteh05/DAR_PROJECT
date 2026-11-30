package com.resqnet.common.model;

import java.util.EnumSet;
import java.util.Set;

/**
 * Incident lifecycle: REPORTED, DISPATCHED, ON_SCENE, RESOLVED, CLOSED, with CANCELLED reachable
 * from any active state (false alarm, duplicate report). DISPATCHED and ON_SCENE are normally
 * reached automatically, on the first dispatch and the first arrival of a team.
 */
public enum IncidentStatus {
    REPORTED("Reported"),
    DISPATCHED("Dispatched"),
    ON_SCENE("On scene"),
    RESOLVED("Resolved"),
    CLOSED("Closed"),
    CANCELLED("Cancelled");

    private final String label;

    IncidentStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean isActive() {
        return this == REPORTED || this == DISPATCHED || this == ON_SCENE;
    }

    public boolean isTerminal() {
        return this == CLOSED || this == CANCELLED;
    }

    /** Transitions an operator may request explicitly. */
    public Set<IncidentStatus> manualTransitions() {
        return switch (this) {
            case REPORTED -> EnumSet.of(RESOLVED, CANCELLED);
            case DISPATCHED -> EnumSet.of(ON_SCENE, RESOLVED, CANCELLED);
            case ON_SCENE -> EnumSet.of(RESOLVED);
            case RESOLVED -> EnumSet.of(CLOSED);
            case CLOSED, CANCELLED -> EnumSet.noneOf(IncidentStatus.class);
        };
    }

    public boolean canTransitionTo(IncidentStatus target) {
        return manualTransitions().contains(target);
    }
}
