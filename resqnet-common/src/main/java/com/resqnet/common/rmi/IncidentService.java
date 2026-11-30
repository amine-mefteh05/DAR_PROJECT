package com.resqnet.common.rmi;

import com.resqnet.common.dto.IncidentDetails;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.NewIncidentRequest;
import com.resqnet.common.error.ResqnetException;
import com.resqnet.common.model.IncidentStatus;
import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/** Incident management. Every state change is persisted, audited and broadcast over JMS. */
public interface IncidentService extends Remote {

    /** Reports a new emergency on behalf of the operator's coordination center. */
    IncidentDto report(String token, NewIncidentRequest request) throws RemoteException, ResqnetException;

    List<IncidentDto> list(String token, boolean activeOnly) throws RemoteException, ResqnetException;

    IncidentDetails details(String token, String incidentCode) throws RemoteException, ResqnetException;

    /**
     * Requests an explicit status transition (see {@link IncidentStatus#manualTransitions()}).
     * Resolving or cancelling an incident releases its engaged teams.
     */
    IncidentDto changeStatus(String token, String incidentCode, IncidentStatus target, String note)
            throws RemoteException, ResqnetException;

    /** Appends an operator note to the incident history. */
    IncidentDto addNote(String token, String incidentCode, String note) throws RemoteException, ResqnetException;
}
