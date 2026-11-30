package com.resqnet.fieldsim;

import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.jndi.JmsNames;
import com.resqnet.common.jndi.JndiSupport;
import com.resqnet.common.messaging.DispatchOrder;
import com.resqnet.common.messaging.EventType;
import com.resqnet.common.messaging.FieldReport;
import com.resqnet.common.messaging.JsonCodec;
import com.resqnet.common.messaging.LiveEvent;
import com.resqnet.common.messaging.MessageProps;
import com.resqnet.common.messaging.SimulationCommand;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.DeliveryMode;
import jakarta.jms.Destination;
import jakarta.jms.JMSConsumer;
import jakarta.jms.JMSContext;
import jakarta.jms.JMSException;
import jakarta.jms.JMSProducer;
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
 * JMS side of the simulated field units. Every unit owns a consumer on the shared dispatch queue with
 * the selector {@code teamCode = '<its code>'} (point-to-point: an order is consumed exactly once, by
 * its addressee). Orders sent while a unit is offline wait in the queue until they expire.
 */
final class FieldRadio implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(FieldRadio.class);

    private final JMSContext root;
    private final JMSContext reportsContext;
    private final JMSProducer reportsProducer;
    private final Destination dispatchQueue;
    private final Destination reportsQueue;
    private final Destination simulationTopic;
    private final Destination teamsTopic;
    private final List<JMSContext> unitContexts = new ArrayList<>();

    FieldRadio(String brokerUrl, String user, String password) throws NamingException {
        Context jndi = JndiSupport.messaging(brokerUrl);
        try {
            ConnectionFactory factory = JndiSupport.lookup(jndi, JmsNames.CONNECTION_FACTORY, ConnectionFactory.class);
            dispatchQueue = JndiSupport.lookup(jndi, JmsNames.QUEUE_DISPATCH, Destination.class);
            reportsQueue = JndiSupport.lookup(jndi, JmsNames.QUEUE_FIELD_REPORTS, Destination.class);
            simulationTopic = JndiSupport.lookup(jndi, JmsNames.TOPIC_SIMULATION, Destination.class);
            teamsTopic = JndiSupport.lookup(jndi, JmsNames.TOPIC_TEAMS, Destination.class);
            root = factory.createContext(user, password, JMSContext.AUTO_ACKNOWLEDGE);
        } finally {
            JndiSupport.closeQuietly(jndi);
        }
        reportsContext = root.createContext(JMSContext.AUTO_ACKNOWLEDGE);
        reportsProducer = reportsContext.createProducer().setDeliveryMode(DeliveryMode.PERSISTENT);
    }

    /** Subscribes one unit to its own dispatch orders (one session per unit, shared connection). */
    synchronized void listenForOrders(String teamCode, Consumer<DispatchOrder> handler) {
        JMSContext context = root.createContext(JMSContext.AUTO_ACKNOWLEDGE);
        JMSConsumer consumer = context.createConsumer(dispatchQueue, MessageProps.teamSelector(teamCode));
        consumer.setMessageListener(message -> decode(message, DispatchOrder.class).ifPresent(handler));
        unitContexts.add(context);
    }

    synchronized void listenForSimulationCommands(Consumer<SimulationCommand> handler) {
        JMSContext context = root.createContext(JMSContext.AUTO_ACKNOWLEDGE);
        context.createConsumer(simulationTopic)
                .setMessageListener(message -> decode(message, SimulationCommand.class).ifPresent(handler));
        unitContexts.add(context);
    }

    /** Fleet changes made by supervisors (new team, team in/out of service). */
    synchronized void listenForFleetChanges(Consumer<TeamDto> handler) {
        JMSContext context = root.createContext(JMSContext.AUTO_ACKNOWLEDGE);
        String selector = MessageProps.EVENT_TYPE + " IN ('" + EventType.TEAM_CREATED + "', '" + EventType.TEAM_UPDATED + "')";
        context.createConsumer(teamsTopic, selector).setMessageListener(message ->
                decode(message, LiveEvent.class).ifPresent(event -> handler.accept(event.payloadAs(TeamDto.class))));
        unitContexts.add(context);
    }

    /** Reliable report to the coordination server (persistent message on the field-reports queue). */
    synchronized void send(FieldReport report) {
        reportsProducer.send(reportsQueue, JsonCodec.toJson(report));
        log.info("{} -> server: {}{}", report.teamCode(), report.type(),
                report.note() == null ? "" : " (" + report.note() + ")");
    }

    private static <T> java.util.Optional<T> decode(Message message, Class<T> type) {
        try {
            return java.util.Optional.of(JsonCodec.fromJson(((TextMessage) message).getText(), type));
        } catch (JMSException | RuntimeException e) {
            log.warn("Ignoring unreadable {} message: {}", type.getSimpleName(), e.getMessage());
            return java.util.Optional.empty();
        }
    }

    @Override
    public synchronized void close() {
        unitContexts.forEach(JMSContext::close);
        reportsContext.close();
        root.close();
    }
}
