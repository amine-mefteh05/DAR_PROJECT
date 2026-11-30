package com.resqnet.common.model;

/** Rescue team specialisations. Names and order mirror the IDL enum resqnet::decision::TeamType. */
public enum TeamType {
    FIRE_BRIGADE("Fire brigade", "FIR"),
    AMBULANCE("Ambulance", "AMB"),
    POLICE("Police", "POL"),
    SEARCH_RESCUE("Search & rescue", "SAR"),
    HAZMAT_UNIT("Hazmat unit", "HAZ");

    private final String label;
    private final String codePrefix;

    TeamType(String label, String codePrefix) {
        this.label = label;
        this.codePrefix = codePrefix;
    }

    public String label() {
        return label;
    }

    public String codePrefix() {
        return codePrefix;
    }
}
