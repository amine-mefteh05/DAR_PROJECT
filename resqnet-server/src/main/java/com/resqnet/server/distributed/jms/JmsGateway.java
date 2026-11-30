package com.resqnet.server.distributed.jms;

import com.resqnet.common.dto.MutualAidDto;
import com.resqnet.common.jndi.JmsNames;
import com.resqnet.common.jndi.JndiSupport;
import com.resqnet.common.messaging.DispatchOrder;
import com.resqnet.common.messaging.EventType;
import com.resqnet.common.messaging.FieldReport;
import com.resqnet.common.messaging.JsonCodec;
import com.resqnet.common.messaging.LiveEvent;
import com.resqnet.common.messaging.MessageProps;
import com.resqnet.common.messaging.ServerPulse;
import com.resqnet.common.messaging.SimulationCommand;
import com.resqnet.server.application.EventPublisher;
import com.resqnet.server.monitoring.Metrics;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.DeliveryMode;
import jakarta.jms.Destination;
import jakarta.jms.JMSConsumer;
import jakarta.jms.JMSContext;
import jakarta.jms.JMSException;
import jakarta.jms.JMSProducer;
import jakarta.jms.JMSRuntimeException;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.naming.Context;
import javax.naming.NamingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * JMS side of the coordination server (ActiveMQ Artemis, Jakarta Messaging 3).
 * <ul>
 *   <li>All administered objects are obtained through JNDI (logical names, see jndi.properties).</li>
 *   <li>Publishing is asynchronous: callers enqueue, one publisher thread owns the JMSContext
 *       (a JMSContext must not be used concurrently) and reconnects after broker failures.</li>
 *   <li>Field reports are consumed in a transacted session: if processing fails the message is rolled
 *       back and redelivered by the broker (then dead-lettered after repeated failures).</li>
 *   <li>The server consumes its own SERVER_PULSE events to measure the broker loopback latency.</li>
 * </ul>
 */
public final class JmsGateway implements EventPublisher, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(JmsGateway.class);
    private static final long TELEMETRY_TTL_MILLIS = 10_000;
    private static final long DISPATCH_TTL_MILLIS = Duration.ofMinutes(15).toMillis();
    private static final List<String> DESTINATIONS = List.of(JmsNames.TOPIC_INCIDENTS, JmsNames.TOPIC_TEAMS,
            JmsNames.TOPIC_ASSIGNMENTS, JmsNames.TOPIC_ALERTS, JmsNames.TOPIC_COORDINATION, JmsNames.TOPIC_SYSTEM,
            JmsNames.TOPIC_SIMULATION, JmsNames.QUEUE_DISPATCH, JmsNames.QUEUE_FIELD_REPORTS);

    /** Business handler of reliable field reports. Throwing causes a JMS rollback and redelivery. */
    @FunctionalInterface
    public interface FieldReportHandler {
        void handle(FieldReport report) throws Exception;
    }

    private sealed interface Outgoing permits OutEvent, OutOrder, OutSimulation {
    }

    private record OutEvent(LiveEvent event) implements Outgoing {
    }

    private record OutOrder(DispatchOrder order) implements Outgoing {
    }

    private record OutSimulation(SimulationCommand command) implements Outgoing {
    }

    private final String brokerUrl;
    private final String user;
    private final String password;
    private final Metrics metrics;
    private final BlockingQueue<Outgoing> outgoing = new LinkedBlockingQueue<>(20_000);
    private final Thread publisherThread;
    private volatile FieldReportHandler reportHandler;
    private volatile boolean running = true;
    private volatile boolean connected;
    /** Null until the first connection attempt fails: distinguishes "connecting" from "down". */
    private volatile String lastError;
    private volatile Double loopbackMillis;
    private volatile Instant lastLoopback;

    // owned by the publisher thread
    private ConnectionFactory factory;
    private Map<String, Destination> destinations;
    private JMSContext publisherContext;
    private JMSProducer producer;
    private JMSContext reportsContext;
    private JMSContext pulseContext;

    public JmsGateway(String brokerUrl, String user, String password, Metrics metrics) {
        this.brokerUrl = brokerUrl;
        this.user = user;
        this.password = password;
        this.metrics = metrics;
        this.publisherThread = new Thread(this::publishLoop, "jms-publisher");
        this.publisherThread.setDaemon(true);
    }

    public void start(FieldReportHandler handler) {
        this.reportHandler = handler;
        publisherThread.start();
    }

    // ---------------------------------------------------------------- EventPublisher

    @Override
    public void publish(LiveEvent event) {
        enqueue(new OutEvent(event));
    }

    @Override
    public void sendDispatchOrder(DispatchOrder order) {
        enqueue(new OutOrder(order));
    }

    @Override
    public void publishSimulationCommand(SimulationCommand command) {
        enqueue(new OutSimulation(command));
    }

    private void enqueue(Outgoing message) {
        if (!outgoing.offer(message)) {
            metrics.jmsDropped.increment();
            log.warn("JMS outbound buffer full, message dropped");
        }
    }

    // ---------------------------------------------------------------- state for monitoring

    public boolean isConnected() {
        return connected;
    }

    public String lastError() {
        return lastError;
    }

    public int pendingMessages() {
        return outgoing.size();
    }

    public Double loopbackMillis() {
        return loopbackMillis;
    }

    public Instant lastLoopback() {
        return lastLoopback;
    }

    public String brokerUrl() {
        return brokerUrl.replaceAll("\\?.*", "");
    }

    // ---------------------------------------------------------------- publisher thread

    private void publishLoop() {
        while (running) {
            if (!connected) {
                try {
                    closeContexts(); // contexts broken by an earlier failure, if any
                    connect();
                } catch (Exception e) {
                    lastError = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                    log.warn("JMS broker unavailable ({}), retrying in 3 s", lastError);
                    closeContexts();
                    sleep(3_000);
                    continue;
                }
            }
            Outgoing message;
            try {
                message = outgoing.poll(1, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            if (message == null) {
                continue;
            }
            try {
                send(message);
            } catch (JMSRuntimeException e) {
                lastError = e.getMessage();
                log.warn("JMS send failed ({}), reconnecting", e.getMessage());
                connected = false;
                closeContexts();
                if (!outgoing.offer(message)) {
                    metrics.jmsDropped.increment();
                }
            }
        }
    }

    private void connect() throws NamingException {
        Context jndi = JndiSupport.messaging(brokerUrl);
        try {
            factory = JndiSupport.lookup(jndi, JmsNames.CONNECTION_FACTORY, ConnectionFactory.class);
            Map<String, Destination> found = new HashMap<>();
            for (String name : DESTINATIONS) {
                found.put(name, JndiSupport.lookup(jndi, name, Destination.class));
            }
            destinations = found;
        } finally {
            JndiSupport.closeQuietly(jndi);
        }
        publisherContext = factory.createContext(user, password, JMSContext.AUTO_ACKNOWLEDGE);
        publisherContext.setClientID("resqnet-server-" + ProcessHandle.current().pid());
        publisherContext.setExceptionListener(e -> {
            lastError = e.getMessage();
            connected = false;
            log.warn("JMS connection failure: {}", e.getMessage());
        });
        producer = publisherContext.createProducer();

        reportsContext = factory.createContext(user, password, JMSContext.SESSION_TRANSACTED);
        JMSConsumer reports = reportsContext.createConsumer(destinations.get(JmsNames.QUEUE_FIELD_REPORTS));
        reports.setMessageListener(this::onFieldReport);

        pulseContext = factory.createContext(user, password, JMSContext.AUTO_ACKNOWLEDGE);
        JMSConsumer pulses = pulseContext.createConsumer(destinations.get(JmsNames.TOPIC_SYSTEM),
                MessageProps.EVENT_TYPE + " = '" + EventType.SERVER_PULSE.name() + "'");
        pulses.setMessageListener(this::onPulse);

        connected = true;
        lastError = null;
        log.info("Connected to JMS broker {} ({} destinations resolved through JNDI)", brokerUrl(), destinations.size());
    }

    private void send(Outgoing message) {
        producer.clearProperties();
        switch (message) {
            case OutEvent(LiveEvent event) -> {
                producer.setDeliveryMode(event.type().persistent() ? DeliveryMode.PERSISTENT : DeliveryMode.NON_PERSISTENT)
                        .setTimeToLive(event.type().persistent() ? 0 : TELEMETRY_TTL_MILLIS)
                        .setProperty(MessageProps.EVENT_TYPE, event.type().name())
                        .setProperty(MessageProps.LEVEL, event.level().name());
                if (event.centerCode() != null) {
                    producer.setProperty(MessageProps.CENTER_CODE, event.centerCode());
                }
                if (event.type() == EventType.MUTUAL_AID_REQUESTED || event.type() == EventType.MUTUAL_AID_UPDATED) {
                    MutualAidDto aid = event.payloadAs(MutualAidDto.class);
                    producer.setProperty(MessageProps.TARGET_CENTER, aid.targetCenter())
                            .setProperty(MessageProps.REQUESTING_CENTER, aid.requestingCenter());
                }
                producer.send(destinations.get(event.type().destination()), JsonCodec.toJson(event));
                metrics.jmsPublished.increment();
            }
            case OutOrder(DispatchOrder order) -> {
                producer.setDeliveryMode(DeliveryMode.PERSISTENT)
                        .setTimeToLive(DISPATCH_TTL_MILLIS)
                        .setProperty(MessageProps.TEAM_CODE, order.teamCode())
                        .send(destinations.get(JmsNames.QUEUE_DISPATCH), JsonCodec.toJson(order));
                metrics.jmsDispatchOrders.increment();
            }
            case OutSimulation(SimulationCommand command) -> {
                producer.setDeliveryMode(DeliveryMode.NON_PERSISTENT)
                        .setTimeToLive(60_000)
                        .setProperty(MessageProps.TEAM_CODE, command.teamCode())
                        .send(destinations.get(JmsNames.TOPIC_SIMULATION), JsonCodec.toJson(command));
                metrics.jmsPublished.increment();
            }
        }
    }

    // ---------------------------------------------------------------- consumers

    private void onFieldReport(Message message) {
        FieldReport report;
        try {
            report = JsonCodec.fromJson(((TextMessage) message).getText(), FieldReport.class);
        } catch (JMSException | RuntimeException e) {
            log.warn("Discarding malformed field report: {}", e.toString());
            reportsContext.commit(); // poison message: never redeliver
            return;
        }
        try {
            reportHandler.handle(report);
            reportsContext.commit();
            metrics.jmsReportsConsumed.increment();
        } catch (Exception e) {
            log.warn("Field report {} from {} failed ({}), rolled back for redelivery",
                    report.type(), report.teamCode(), e.toString());
            reportsContext.rollback();
        }
    }

    private void onPulse(Message message) {
        try {
            LiveEvent event = JsonCodec.fromJson(((TextMessage) message).getText(), LiveEvent.class);
            ServerPulse pulse = event.payloadAs(ServerPulse.class);
            Instant now = Instant.now();
            loopbackMillis = Duration.between(pulse.at(), now).toNanos() / 1_000_000.0;
            lastLoopback = now;
        } catch (JMSException | RuntimeException e) {
            log.debug("Ignoring unreadable pulse: {}", e.toString());
        }
    }

    // ---------------------------------------------------------------- lifecycle

    private void closeContexts() {
        for (JMSContext context : new JMSContext[] {pulseContext, reportsContext, publisherContext}) {
            if (context != null) {
                try {
                    context.close();
                } catch (RuntimeException ignored) {
                    // already broken
                }
            }
        }
        pulseContext = null;
        reportsContext = null;
        publisherContext = null;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        running = false;
        publisherThread.interrupt();
        try {
            publisherThread.join(3_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        closeContexts();
    }
}
