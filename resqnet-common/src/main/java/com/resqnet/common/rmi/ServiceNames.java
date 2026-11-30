package com.resqnet.common.rmi;

/** Logical names under which the remote services are bound (RMI registry, accessed through JNDI). */
public final class ServiceNames {

    public static final String AUTH = "resqnet.AuthService";
    public static final String INCIDENTS = "resqnet.IncidentService";
    public static final String TEAMS = "resqnet.TeamService";
    public static final String ALLOCATION = "resqnet.AllocationService";
    public static final String COORDINATION = "resqnet.CoordinationService";
    public static final String MONITORING = "resqnet.MonitoringService";

    private ServiceNames() {
    }
}
