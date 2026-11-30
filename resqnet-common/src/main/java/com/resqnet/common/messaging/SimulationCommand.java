package com.resqnet.common.messaging;

import java.time.Instant;

/** SIMULATION ONLY: instruction for the field-unit simulator, published by the server on the simulation topic. */
public record SimulationCommand(Action action, String teamCode, int durationSeconds, String issuedBy,
                                Instant issuedAt) {

    public enum Action {
        /** Stop the unit's UDP heartbeats (simulated radio failure). */
        CUT_LINK,
        /** Resume the unit's UDP heartbeats. */
        RESTORE_LINK
    }
}
