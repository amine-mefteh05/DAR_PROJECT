package com.resqnet.console.service;

import com.resqnet.common.dto.OperatorSession;
import com.resqnet.common.dto.ServerInfo;
import com.resqnet.common.error.ResqnetException;
import com.resqnet.common.jndi.JndiSupport;
import com.resqnet.common.model.OperatorRole;
import com.resqnet.common.rmi.AllocationService;
import com.resqnet.common.rmi.AuthService;
import com.resqnet.common.rmi.CoordinationService;
import com.resqnet.common.rmi.IncidentService;
import com.resqnet.common.rmi.MonitoringService;
import com.resqnet.common.rmi.ServiceNames;
import com.resqnet.common.rmi.TeamService;
import java.rmi.RemoteException;
import javax.naming.Context;
import javax.naming.NamingException;

/**
 * Client side of the RMI services. The stubs are discovered through JNDI (RMI-registry provider):
 * the console only knows the registry address and the logical service names.
 */
public final class Backend {

    private final String host;
    private final int port;
    private volatile AuthService auth;
    private volatile IncidentService incidents;
    private volatile TeamService teams;
    private volatile AllocationService allocation;
    private volatile CoordinationService coordination;
    private volatile MonitoringService monitoring;
    private volatile OperatorSession session;

    public Backend(String host, int port) {
        this.host = host;
        this.port = port;
    }

    /** Looks up the six remote services through JNDI. */
    public synchronized void connect() throws NamingException {
        Context jndi = JndiSupport.rmiRegistry(host, port);
        try {
            auth = JndiSupport.lookup(jndi, ServiceNames.AUTH, AuthService.class);
            incidents = JndiSupport.lookup(jndi, ServiceNames.INCIDENTS, IncidentService.class);
            teams = JndiSupport.lookup(jndi, ServiceNames.TEAMS, TeamService.class);
            allocation = JndiSupport.lookup(jndi, ServiceNames.ALLOCATION, AllocationService.class);
            coordination = JndiSupport.lookup(jndi, ServiceNames.COORDINATION, CoordinationService.class);
            monitoring = JndiSupport.lookup(jndi, ServiceNames.MONITORING, MonitoringService.class);
        } finally {
            JndiSupport.closeQuietly(jndi);
        }
    }

    public ServerInfo ping() throws NamingException, RemoteException {
        if (auth == null) {
            connect();
        }
        return auth.serverInfo();
    }

    public OperatorSession login(String username, char[] password)
            throws NamingException, RemoteException, ResqnetException {
        if (auth == null) {
            connect();
        }
        session = auth.login(username, password);
        return session;
    }

    public void logout() {
        OperatorSession current = session;
        session = null;
        if (current != null && auth != null) {
            try {
                auth.logout(current.token());
            } catch (RemoteException ignored) {
                // the session expires server side anyway
            }
        }
    }

    public String endpoint() {
        return "rmi://" + host + ":" + port;
    }

    public OperatorSession session() {
        return session;
    }

    public String token() {
        return session == null ? null : session.token();
    }

    public String centerCode() {
        return session == null ? null : session.center().code();
    }

    public boolean isSupervisor() {
        return session != null && session.role() == OperatorRole.SUPERVISOR;
    }

    public IncidentService incidents() {
        return incidents;
    }

    public TeamService teams() {
        return teams;
    }

    public AllocationService allocation() {
        return allocation;
    }

    public CoordinationService coordination() {
        return coordination;
    }

    public MonitoringService monitoring() {
        return monitoring;
    }
}
