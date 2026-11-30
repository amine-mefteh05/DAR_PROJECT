package com.resqnet.common.jndi;

import java.util.Hashtable;
import javax.naming.Context;
import javax.naming.InitialContext;
import javax.naming.NamingException;

/**
 * JNDI is the single discovery mechanism of RESQNET:
 * <ul>
 *   <li><b>RMI services</b> are bound and looked up through the JDK's RMI-registry JNDI provider
 *       ({@code rmi://host:port}), so clients only know logical service names.</li>
 *   <li><b>JMS administered objects</b> (connection factory, topics, queues) are looked up through the
 *       ActiveMQ Artemis JNDI provider. Logical names ({@code topic/incidents}) are mapped to physical
 *       broker addresses in {@code jndi.properties}; only the broker URL changes per deployment.</li>
 * </ul>
 */
public final class JndiSupport {

    public static final String RMI_REGISTRY_FACTORY = "com.sun.jndi.rmi.registry.RegistryContextFactory";
    public static final String ARTEMIS_FACTORY = "org.apache.activemq.artemis.jndi.ActiveMQInitialContextFactory";
    /** Artemis JNDI environment entry that defines the connection factory bound as "ConnectionFactory". */
    public static final String CONNECTION_FACTORY_ENTRY = "connectionFactory." + JmsNames.CONNECTION_FACTORY;

    private JndiSupport() {
    }

    /** JNDI context backed by the RMI registry running at {@code host:port}. */
    public static Context rmiRegistry(String host, int port) throws NamingException {
        Hashtable<String, Object> env = new Hashtable<>();
        env.put(Context.INITIAL_CONTEXT_FACTORY, RMI_REGISTRY_FACTORY);
        env.put(Context.PROVIDER_URL, "rmi://" + host + ":" + port);
        return new InitialContext(env);
    }

    /**
     * JNDI context exposing the JMS administered objects. Destination mappings come from the
     * {@code jndi.properties} resource; {@code brokerUrl} (when not null) overrides the connection URL.
     */
    public static Context messaging(String brokerUrl) throws NamingException {
        Hashtable<String, Object> env = new Hashtable<>();
        env.put(Context.INITIAL_CONTEXT_FACTORY, ARTEMIS_FACTORY);
        if (brokerUrl != null && !brokerUrl.isBlank()) {
            env.put(CONNECTION_FACTORY_ENTRY, brokerUrl);
        }
        return new InitialContext(env);
    }

    @SuppressWarnings("unchecked")
    public static <T> T lookup(Context context, String name, Class<T> type) throws NamingException {
        Object found = context.lookup(name);
        if (!type.isInstance(found)) {
            throw new NamingException("JNDI name '" + name + "' is bound to " + found.getClass().getName()
                    + ", expected " + type.getName());
        }
        return (T) found;
    }

    public static void closeQuietly(Context context) {
        if (context != null) {
            try {
                context.close();
            } catch (NamingException ignored) {
                // best effort
            }
        }
    }
}
