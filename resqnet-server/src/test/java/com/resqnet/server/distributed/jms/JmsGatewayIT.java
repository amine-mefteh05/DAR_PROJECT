package com.resqnet.server.distributed.jms;

import static org.assertj.core.api.Assertions.assertThat;

import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.jndi.JmsNames;
import com.resqnet.common.jndi.JndiSupport;
import com.resqnet.common.messaging.DispatchOrder;
import com.resqnet.common.messaging.EventType;
import com.resqnet.common.messaging.FieldReport;
import com.resqnet.common.messaging.JsonCodec;
import com.resqnet.common.messaging.LiveEvent;
import com.resqnet.common.messaging.MessageProps;
import com.resqnet.common.model.EventLevel;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.Severity;
import com.resqnet.common.testing.Fixtures;
import com.resqnet.server.monitoring.Metrics;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.Destination;
import jakarta.jms.JMSConsumer;
import jakarta.jms.JMSContext;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.naming.Context;
import org.apache.activemq.artemis.core.config.impl.ConfigurationImpl;
import org.apache.activemq.artemis.core.server.embedded.EmbeddedActiveMQ;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Real JMS: embedded ActiveMQ Artemis broker, JNDI lookups, selectors, queues and transacted redelivery. */
class JmsGatewayIT {

    private static EmbeddedActiveMQ broker;
    private static JmsGateway gateway;
    private static String url;
    private static final List<FieldReport> handled = new CopyOnWriteArrayList<>();
    private static final AtomicInteger attempts = new AtomicInteger();

    @BeforeAll
    static void startBroker() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        Path dir = Files.createTempDirectory("artemis-test");
        ConfigurationImpl config = new ConfigurationImpl();
        config.setPersistenceEnabled(false);
        config.setSecurityEnabled(false);
        config.setBrokerInstance(dir.toFile());
        config.addAcceptorConfiguration("tcp", "tcp://127.0.0.1:" + port);
        broker = new EmbeddedActiveMQ().setConfiguration(config);
        broker.start();
        url = "tcp://127.0.0.1:" + port;
        gateway = new JmsGateway(url + "?reconnectAttempts=2", "test", "test", new Metrics());
        gateway.start(report -> {
            // first delivery of the "flaky" report fails: the transacted session must redeliver it
            if ("FLAKY".equals(report.note()) && attempts.incrementAndGet() == 1) {
                throw new IllegalStateException("simulated database outage");
            }
            handled.add(report);
        });
        long deadline = System.currentTimeMillis() + 15_000;
        while (!gateway.isConnected() && System.currentTimeMillis() < deadline) {
            Thread.sleep(100);
        }
        assertThat(gateway.isConnected()).as("gateway connected through JNDI").isTrue();
    }

    @AfterAll
    static void stopBroker() throws Exception {
        if (gateway != null) {
            gateway.close();
        }
        if (broker != null) {
            broker.stop();
        }
    }

    @Test
    void eventsArePublishedAsJsonOnTheirTopicWithSelectorProperties() throws Exception {
        try (Client client = new Client()) {
            JMSConsumer criticalIncidents = client.context.createConsumer(client.lookup(JmsNames.TOPIC_INCIDENTS),
                    MessageProps.EVENT_TYPE + " = 'INCIDENT_CREATED' AND " + MessageProps.LEVEL + " = 'CRITICAL'");
            gateway.publish(LiveEvent.of(EventType.INCIDENT_CREATED, "test", "ARI", EventLevel.INFO, "minor", Fixtures.incident()));
            gateway.publish(LiveEvent.of(EventType.INCIDENT_CREATED, "test", "ARI", EventLevel.CRITICAL, "major", Fixtures.incident()));

            Message received = criticalIncidents.receive(5_000);
            assertThat(received).isNotNull();
            assertThat(received.getStringProperty(MessageProps.CENTER_CODE)).isEqualTo("ARI");
            LiveEvent event = JsonCodec.fromJson(((TextMessage) received).getText(), LiveEvent.class);
            assertThat(event.summary()).isEqualTo("major");
            assertThat(event.payloadAs(IncidentDto.class)).isEqualTo(Fixtures.incident());
            assertThat(criticalIncidents.receive(300)).as("the INFO event is filtered by the selector").isNull();
        }
    }

    @Test
    void dispatchOrdersReachOnlyTheAddressedUnit() throws Exception {
        try (Client client = new Client()) {
            Destination queue = client.lookup(JmsNames.QUEUE_DISPATCH);
            JMSConsumer amb01 = client.context.createConsumer(queue, MessageProps.teamSelector("AMB-01"));
            JMSContext second = client.context.createContext(JMSContext.AUTO_ACKNOWLEDGE);
            JMSConsumer fir01 = second.createConsumer(queue, MessageProps.teamSelector("FIR-01"));

            gateway.sendDispatchOrder(new DispatchOrder(DispatchOrder.OrderType.DISPATCH, 42, "FIR-01", "INC-2026-0107",
                    "Apartment fire", IncidentCategory.FIRE, Severity.CRITICAL, new GeoPoint(36.8, 10.13),
                    "Proceed", "tester", Instant.now()));

            Message forFire = fir01.receive(5_000);
            assertThat(forFire).isNotNull();
            assertThat(JsonCodec.fromJson(((TextMessage) forFire).getText(), DispatchOrder.class).assignmentId())
                    .isEqualTo(42);
            assertThat(forFire.getJMSExpiration()).as("dispatch orders expire").isPositive();
            assertThat(amb01.receive(300)).isNull();
            second.close();
        }
    }

    @Test
    void failedFieldReportIsRolledBackAndRedelivered() throws Exception {
        try (Client client = new Client()) {
            FieldReport report = new FieldReport(FieldReport.ReportType.ARRIVED_ON_SCENE, "FIR-01", 42L,
                    new GeoPoint(36.8, 10.13), Instant.now(), "FLAKY");
            client.context.createProducer().send(client.lookup(JmsNames.QUEUE_FIELD_REPORTS), JsonCodec.toJson(report));

            long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(10);
            while (handled.stream().noneMatch(r -> "FLAKY".equals(r.note())) && System.currentTimeMillis() < deadline) {
                Thread.sleep(50);
            }
            assertThat(attempts.get()).as("first attempt failed, second succeeded").isEqualTo(2);
            assertThat(handled).filteredOn(r -> "FLAKY".equals(r.note())).hasSize(1);
        }
    }

    /** A plain JMS client obtaining its administered objects through JNDI, as consoles and units do. */
    private static final class Client implements AutoCloseable {
        private final Context jndi;
        private final JMSContext context;

        Client() throws Exception {
            jndi = JndiSupport.messaging(url);
            ConnectionFactory factory = JndiSupport.lookup(jndi, JmsNames.CONNECTION_FACTORY, ConnectionFactory.class);
            context = factory.createContext("test", "test");
        }

        Destination lookup(String name) throws Exception {
            return JndiSupport.lookup(jndi, name, Destination.class);
        }

        @Override
        public void close() {
            context.close();
            JndiSupport.closeQuietly(jndi);
        }
    }
}
