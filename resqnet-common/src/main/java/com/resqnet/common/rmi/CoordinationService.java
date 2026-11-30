package com.resqnet.common.rmi;

import com.resqnet.common.dto.CenterSnapshot;
import com.resqnet.common.dto.MutualAidDto;
import com.resqnet.common.error.ResqnetException;
import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/** Multi-center coordination: shared operational picture and mutual-aid requests between centers. */
public interface CoordinationService extends Remote {

    List<CenterSnapshot> centers(String token) throws RemoteException, ResqnetException;

    /** Asks the team's home center to lend it for an incident of the operator's center. */
    MutualAidDto requestMutualAid(String token, String incidentCode, String teamCode, String message)
            throws RemoteException, ResqnetException;

    /** Accepting a request dispatches the team immediately (validated like any other dispatch). */
    MutualAidDto respond(String token, long requestId, boolean accept, String note)
            throws RemoteException, ResqnetException;

    /** Requests sent or received by the operator's center. */
    List<MutualAidDto> mutualAidRequests(String token, boolean openOnly) throws RemoteException, ResqnetException;
}
