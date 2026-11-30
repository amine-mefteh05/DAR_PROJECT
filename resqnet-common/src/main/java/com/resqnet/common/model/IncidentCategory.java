package com.resqnet.common.model;

/** Incident categories. Names and declaration order mirror the IDL enum resqnet::decision::IncidentCategory. */
public enum IncidentCategory {
    FIRE("Fire"),
    ROAD_ACCIDENT("Road accident"),
    FLOOD("Flood"),
    NATURAL_DISASTER("Natural disaster"),
    MEDICAL_EMERGENCY("Medical emergency"),
    HAZMAT("Hazardous materials"),
    OTHER("Other");

    private final String label;

    IncidentCategory(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
