package com.resqnet.common.rmi;

import com.resqnet.common.dto.AllocationAdvice;
import com.resqnet.common.dto.AssignmentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.error.ResqnetException;
import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/**
 * Resource allocation. Recommendations come from the Python decision engine (CORBA); every
 * dispatch is validated and committed by the Java server, which is the single source of truth.
 */
public interface AllocationService extends Remote {

    /** Asks the CORBA decision engine to rank the dispatchable teams for an incident. */
    AllocationAdvice recommend(String token, String incidentCode, int maxResults)
            throws RemoteException, ResqnetException;

    /**
     * Dispatches a team of the operator's center to an incident. Fails with a ConflictException when the
     * team is no longer available, unreachable, or already engaged (concurrent dispatches are serialised).
     */
    AssignmentDto dispatch(String token, String incidentCode, String teamCode)
            throws RemoteException, ResqnetException;

    /** Cancels an active assignment and recalls the team. */
    AssignmentDto cancel(String token, long assignmentId, String reason) throws RemoteException, ResqnetException;

    List<AssignmentDto> activeAssignments(String token) throws RemoteException, ResqnetException;

    /** Latest triage ranking of active incidents, computed by the decision engine. */
    List<IncidentPriorityDto> priorities(String token) throws RemoteException, ResqnetException;
}
