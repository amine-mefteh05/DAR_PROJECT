package com.resqnet.common.model;

public enum AssignmentStatus {
    DISPATCHED("Dispatched"),
    ON_SCENE("On scene"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled");

    private final String label;

    AssignmentStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean isActive() {
        return this == DISPATCHED || this == ON_SCENE;
    }
}
