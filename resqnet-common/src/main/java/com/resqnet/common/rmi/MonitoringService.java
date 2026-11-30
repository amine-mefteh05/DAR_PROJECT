package com.resqnet.common.rmi;

import com.resqnet.common.dto.AgentLinkDto;
import com.resqnet.common.dto.DashboardSnapshot;
import com.resqnet.common.dto.SystemEventDto;
import com.resqnet.common.dto.SystemStatus;
import com.resqnet.common.error.ResqnetException;
import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/** Operational dashboard figures and technical monitoring of the distributed system. */
public interface MonitoringService extends Remote {

    DashboardSnapshot dashboard(String token) throws RemoteException, ResqnetException;

    SystemStatus systemStatus(String token) throws RemoteException, ResqnetException;

    List<SystemEventDto> recentEvents(String token, int limit) throws RemoteException, ResqnetException;

    List<AgentLinkDto> agentLinks(String token) throws RemoteException, ResqnetException;

    /**
     * SIMULATION ONLY: asks the field-unit simulator to cut a unit's radio link (its UDP heartbeats stop)
     * for {@code durationSeconds} (0 = until restored), to demonstrate failure detection.
     */
    void simulateLinkFailure(String token, String teamCode, int durationSeconds)
            throws RemoteException, ResqnetException;

    /** SIMULATION ONLY: restores a unit's radio link. */
    void restoreLink(String token, String teamCode) throws RemoteException, ResqnetException;
}
