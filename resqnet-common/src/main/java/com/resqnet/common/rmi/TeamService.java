package com.resqnet.common.rmi;

import com.resqnet.common.dto.NewTeamRequest;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.error.ResqnetException;
import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/** Rescue-team (fleet) management. */
public interface TeamService extends Remote {

    List<TeamDto> list(String token) throws RemoteException, ResqnetException;

    TeamDto get(String token, String teamCode) throws RemoteException, ResqnetException;

    /** Registers a new team in the supervisor's coordination center (SUPERVISOR role). */
    TeamDto create(String token, NewTeamRequest request) throws RemoteException, ResqnetException;

    /** Takes an idle team out of service, or back into service (SUPERVISOR role). */
    TeamDto setInService(String token, String teamCode, boolean inService, String reason)
            throws RemoteException, ResqnetException;
}
