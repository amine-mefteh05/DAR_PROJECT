package com.resqnet.server.distributed.rmi;

import com.resqnet.common.jndi.JndiSupport;
import java.io.ObjectInputFilter;
import java.rmi.NoSuchObjectException;
import java.rmi.Remote;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.naming.Context;
import javax.naming.NamingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Creates the RMI registry, exports the remote services on a fixed port (firewall / Docker friendly)
 * and binds them through JNDI (RMI-registry service provider).
 *
 * <p>Security: every exported object gets a deserialization filter. Only RESQNET contract classes and
 * a few JDK value types may be deserialized from remote arguments; anything else (gadget chains) is
 * rejected before instantiation.
 */
public final class RmiServer implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(RmiServer.class);

    static final ObjectInputFilter ARGUMENT_FILTER = ObjectInputFilter.Config.createFilter(
            "maxdepth=12;maxrefs=4000;maxbytes=262144;maxarray=10000;"
                    + "com.resqnet.common.**;java.lang.*;java.util.*;java.time.*;!*");

    private final String hostname;
    private final int registryPort;
    private final int objectPort;
    private final List<Remote> exported = new ArrayList<>();
    private final Map<String, Remote> bound = new LinkedHashMap<>();
    private Registry registry;
    private Context jndi;

    public RmiServer(String hostname, int registryPort, int objectPort) {
        this.hostname = hostname;
        this.registryPort = registryPort;
        this.objectPort = objectPort;
        // Host name embedded in the stubs: must be reachable by the clients (set before any export).
        System.setProperty("java.rmi.server.hostname", hostname);
    }

    public void start(Map<String, Remote> services) throws RemoteException, NamingException {
        registry = LocateRegistry.createRegistry(registryPort);
        jndi = JndiSupport.rmiRegistry("localhost", registryPort);
        for (Map.Entry<String, Remote> service : services.entrySet()) {
            Remote stub = UnicastRemoteObject.exportObject(service.getValue(), objectPort, ARGUMENT_FILTER);
            exported.add(service.getValue());
            jndi.rebind(service.getKey(), stub);
            bound.put(service.getKey(), stub);
        }
        log.info("RMI registry on port {}, {} services exported on port {} (hostname {}), bound via JNDI: {}",
                registryPort, services.size(), objectPort, hostname, bound.keySet());
    }

    /** Lists the registry content (used by the health probe). */
    public int boundServices() throws RemoteException {
        return registry.list().length;
    }

    public String endpoint() {
        return "rmi://" + hostname + ":" + registryPort + " (objects on " + objectPort + ")";
    }

    @Override
    public void close() {
        for (String name : bound.keySet()) {
            try {
                jndi.unbind(name);
            } catch (NamingException ignored) {
                // shutting down
            }
        }
        for (Remote remote : exported) {
            try {
                UnicastRemoteObject.unexportObject(remote, true);
            } catch (NoSuchObjectException ignored) {
                // already unexported
            }
        }
        if (registry != null) {
            try {
                UnicastRemoteObject.unexportObject(registry, true);
            } catch (NoSuchObjectException ignored) {
                // already unexported
            }
        }
        JndiSupport.closeQuietly(jndi);
    }
}
