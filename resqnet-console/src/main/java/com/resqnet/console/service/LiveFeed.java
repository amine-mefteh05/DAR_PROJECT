package com.resqnet.console.service;

import com.resqnet.common.jndi.JmsNames;
import com.resqnet.common.jndi.JndiSupport;
import com.resqnet.common.messaging.JsonCodec;
import com.resqnet.common.messaging.LiveEvent;
import com.resqnet.common.messaging.MessageProps;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.Destination;
import jakarta.jms.JMSContext;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.naming.Context;
import javax.naming.NamingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Asynchronous live feed of the console: subscribes (non-durably) to the RESQNET topics through JNDI.
 * The coordination topic is filtered with a message selector so that a console only receives the
 * mutual-aid traffic of its own center. The Artemis connection reconnects automatically.
 */
public final class LiveFeed implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(LiveFeed.class);
    private static final List<String> BROADCAST_TOPICS = List.of(JmsNames.TOPIC_INCIDENTS, JmsNames.TOPIC_TEAMS,
            JmsNames.TOPIC_ASSIGNMENTS, JmsNames.TOPIC_ALERTS, JmsNames.TOPIC_SYSTEM);

    private final String brokerUrl;
    private final String user;
    private final String password;
    private final List<JMSContext> contexts = new ArrayList<>();

    public LiveFeed(String brokerUrl, String user, String password) {
        this.brokerUrl = brokerUrl;
        this.user = user;
        this.password = password;
    }

    /** @param onEvent called on a JMS delivery thread (callers hop to the FX thread themselves) */
    public synchronized void start(String centerCode, Consumer<LiveEvent> onEvent) throws NamingException {
        Context jndi = JndiSupport.messaging(brokerUrl);
        try {
            ConnectionFactory factory = JndiSupport.lookup(jndi, JmsNames.CONNECTION_FACTORY, ConnectionFactory.class);
            JMSContext root = factory.createContext(user, password, JMSContext.AUTO_ACKNOWLEDGE);
            contexts.add(root);
            for (String topic : BROADCAST_TOPICS) {
                JMSContext session = root.createContext(JMSContext.AUTO_ACKNOWLEDGE);
                contexts.add(session);
                session.createConsumer(JndiSupport.lookup(jndi, topic, Destination.class))
                        .setMessageListener(message -> deliver(message, onEvent));
            }
            JMSContext coordination = root.createContext(JMSContext.AUTO_ACKNOWLEDGE);
            contexts.add(coordination);
            coordination.createConsumer(JndiSupport.lookup(jndi, JmsNames.TOPIC_COORDINATION, Destination.class),
                            MessageProps.centerCoordinationSelector(centerCode))
                    .setMessageListener(message -> deliver(message, onEvent));
            log.info("Live feed subscribed to {} topics on {}", BROADCAST_TOPICS.size() + 1, brokerUrl.replaceAll("\\?.*", ""));
        } finally {
            JndiSupport.closeQuietly(jndi);
        }
    }

    private static void deliver(Message message, Consumer<LiveEvent> onEvent) {
        try {
            onEvent.accept(JsonCodec.fromJson(((TextMessage) message).getText(), LiveEvent.class));
        } catch (JMSException | RuntimeException e) {
            log.warn("Ignoring unreadable live event: {}", e.getMessage());
        }
    }

    @Override
    public synchronized void close() {
        for (int i = contexts.size() - 1; i >= 0; i--) {
            try {
                contexts.get(i).close();
            } catch (RuntimeException ignored) {
                // closing anyway
            }
        }
        contexts.clear();
    }
}
