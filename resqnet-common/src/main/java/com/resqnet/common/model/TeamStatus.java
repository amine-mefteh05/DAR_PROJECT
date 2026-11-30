package com.resqnet.common.model;

/** Operational status of a rescue team. Names and order mirror the IDL enum resqnet::decision::TeamState. */
public enum TeamStatus {
    AVAILABLE("Available"),
    EN_ROUTE("En route"),
    ON_SCENE("On scene"),
    RETURNING("Returning"),
    OUT_OF_SERVICE("Out of service");

    private final String label;

    TeamStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** A team can receive a new mission when idle at base or on its way back to it. */
    public boolean isDispatchable() {
        return this == AVAILABLE || this == RETURNING;
    }

    public boolean isEngaged() {
        return this == EN_ROUTE || this == ON_SCENE;
    }
}
