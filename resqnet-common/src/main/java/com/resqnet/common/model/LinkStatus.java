package com.resqnet.common.model;

/** Connectivity of a field unit, derived from its UDP heartbeats. */
public enum LinkStatus {
    /** No heartbeat received since the server started. */
    UNKNOWN("No signal yet"),
    ONLINE("Online"),
    /** Heartbeats stopped for longer than the configured timeout. */
    LOST("Link lost");

    private final String label;

    LinkStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
