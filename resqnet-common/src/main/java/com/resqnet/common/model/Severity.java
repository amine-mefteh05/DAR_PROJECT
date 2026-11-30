package com.resqnet.common.model;

/** Incident severity, from least to most urgent. The numeric level is shared with the CORBA contract. */
public enum Severity {
    LOW(1, "Low"),
    MODERATE(2, "Moderate"),
    HIGH(3, "High"),
    CRITICAL(4, "Critical");

    private final int level;
    private final String label;

    Severity(int level, String label) {
        this.level = level;
        this.label = label;
    }

    public int level() {
        return level;
    }

    public String label() {
        return label;
    }

    public static Severity ofLevel(int level) {
        for (Severity s : values()) {
            if (s.level == level) {
                return s;
            }
        }
        throw new IllegalArgumentException("Unknown severity level " + level);
    }
}
