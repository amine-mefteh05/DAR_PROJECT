package com.resqnet.common.model;

public enum OperatorRole {
    /** Reports incidents, dispatches teams and handles mutual aid. */
    DISPATCHER,
    /** Dispatcher rights plus fleet management (create teams, take teams in or out of service). */
    SUPERVISOR,
    /** Technical account used by the field-unit gateway (simulator). */
    FIELD_GATEWAY
}
