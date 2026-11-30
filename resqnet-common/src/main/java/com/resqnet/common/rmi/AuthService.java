package com.resqnet.common.rmi;

import com.resqnet.common.dto.OperatorSession;
import com.resqnet.common.dto.ServerInfo;
import com.resqnet.common.error.ResqnetException;
import java.rmi.Remote;
import java.rmi.RemoteException;

/** Operator authentication. Every other remote operation requires the session token returned by login. */
public interface AuthService extends Remote {

    /** Public, unauthenticated: used by clients to test connectivity and display the server version. */
    ServerInfo serverInfo() throws RemoteException;

    /**
     * Opens a session. Fails with an AuthenticationException for bad credentials or a locked account.
     * The password is passed as a char array so the caller can wipe it after the call.
     */
    OperatorSession login(String username, char[] password) throws RemoteException, ResqnetException;

    void logout(String token) throws RemoteException;
}
