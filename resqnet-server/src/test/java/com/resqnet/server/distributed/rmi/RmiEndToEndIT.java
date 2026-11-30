package com.resqnet.server.distributed.rmi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.resqnet.common.dto.AgentLinkDto;
import com.resqnet.common.dto.IncidentDetails;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.NewIncidentRequest;
import com.resqnet.common.dto.OperatorSession;
import com.resqnet.common.dto.TelemetryStats;
import com.resqnet.common.error.AuthenticationException;
import com.resqnet.common.error.ValidationException;
import com.resqnet.common.jndi.JndiSupport;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.Severity;
import com.resqnet.common.rmi.AuthService;
import com.resqnet.common.rmi.IncidentService;
import com.resqnet.common.rmi.MonitoringService;
import com.resqnet.common.rmi.ServiceNames;
import com.resqnet.common.rmi.TeamService;
import com.resqnet.server.application.LinkMonitor;
import com.resqnet.server.application.MonitoringManager;
import com.resqnet.server.monitoring.HealthMonitor;
import com.resqnet.server.monitoring.Metrics;
import com.resqnet.server.support.TestHarness;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InvalidClassException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.net.ServerSocket;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import javax.naming.Context;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Real RMI over TCP: registry, exported objects, JNDI lookups, serialization and exception transport. */
class RmiEndToEndIT {

    private static TestHarness h;
    private static RmiServer server;
    private static Context jndi;
    private static final Metrics METRICS = new Metrics();

    @BeforeAll
    static void startServer() throws Exception {
        h = new TestHarness();
        int registryPort = freePort();
        int objectPort = freePort();
        LinkMonitor noLinks = new LinkMonitor() {
            @Override
            public List<AgentLinkDto> links() {
                return List.of();
            }

            @Override
            public TelemetryStats stats() {
                return new TelemetryStats(0, 8000, 0, 0, 0, 0, 0, 0);
            }
        };
        MonitoringManager monitoring = new MonitoringManager(h.db, h.repos, new HealthMonitor(h.clock, (a, b) -> { }),
                noLinks, METRICS, h.sessions, h.journal, h.publisher, h.clock, Instant.now());
        server = new RmiServer("localhost", registryPort, objectPort);
        server.start(RemoteServices.create(new RemoteServices.Managers(h.auth, h.incidents, h.teams, h.allocation,
                h.coordination, monitoring, h.sessions, METRICS, "test", Instant.now(), code -> { })));
        jndi = JndiSupport.rmiRegistry("localhost", registryPort);
    }

    @AfterAll
    static void stopServer() {
        JndiSupport.closeQuietly(jndi);
        if (server != null) {
            server.close();
        }
        if (h != null) {
            h.close();
        }
    }

    @Test
    void operatorWorkflowThroughJndiDiscoveredRemoteServices() throws Exception {
        AuthService auth = JndiSupport.lookup(jndi, ServiceNames.AUTH, AuthService.class);
        IncidentService incidents = JndiSupport.lookup(jndi, ServiceNames.INCIDENTS, IncidentService.class);
        TeamService teams = JndiSupport.lookup(jndi, ServiceNames.TEAMS, TeamService.class);

        assertThat(auth.serverInfo().product()).isEqualTo("RESQNET Coordination Server");
        OperatorSession session = auth.login("tunis.dispatch", TestHarness.PASSWORD.toCharArray());
        assertThat(session.center().code()).isEqualTo("TUN");

        assertThat(teams.list(session.token())).hasSize(16);
        assertThat(incidents.list(session.token(), true)).extracting(IncidentDto::code).hasSize(6);

        IncidentDto created = incidents.report(session.token(), TestHarness.fireInBardo());
        IncidentDetails details = incidents.details(session.token(), created.code());
        assertThat(details.incident().title()).isEqualTo("Apartment fire, residents trapped");
        assertThat(details.history()).extracting(e -> e.action()).containsExactly("REPORTED");
        assertThat(METRICS.rmiCalls.sum()).isGreaterThanOrEqualTo(5);
    }

    @Test
    void businessExceptionsCrossTheWireWithTheirType() throws Exception {
        AuthService auth = JndiSupport.lookup(jndi, ServiceNames.AUTH, AuthService.class);
        IncidentService incidents = JndiSupport.lookup(jndi, ServiceNames.INCIDENTS, IncidentService.class);
        MonitoringService monitoring = JndiSupport.lookup(jndi, ServiceNames.MONITORING, MonitoringService.class);

        assertThatThrownBy(() -> auth.login("tunis.dispatch", "wrong-password".toCharArray()))
                .isInstanceOf(AuthenticationException.class);
        assertThatThrownBy(() -> incidents.list("forged-token", true))
                .isInstanceOf(AuthenticationException.class);

        String token = auth.login("ariana.dispatch", TestHarness.PASSWORD.toCharArray()).token();
        NewIncidentRequest invalid = new NewIncidentRequest("x", IncidentCategory.FIRE, Severity.LOW, null, null,
                new GeoPoint(36.8, 10.2), 0);
        assertThatThrownBy(() -> incidents.report(token, invalid))
                .isInstanceOf(ValidationException.class).hasMessageContaining("Title");
        assertThat(monitoring.dashboard(token).incidentsActive()).isEqualTo(6);
    }

    @Test
    void deserializationFilterOnlyAcceptsContractClasses() throws Exception {
        record Harmless(String value) implements Serializable {
        }
        assertThat(roundTrip(TestHarness.fireInBardo())).isEqualTo(TestHarness.fireInBardo());
        // A JDK class outside the allow-list (as used in deserialization gadget chains) is refused
        assertThatThrownBy(() -> roundTrip(new ConcurrentHashMap<>(java.util.Map.of("k", "v"))))
                .isInstanceOf(InvalidClassException.class);
        // So is any application class that is not part of the RESQNET contract
        assertThatThrownBy(() -> roundTrip(new Harmless("x"))).isInstanceOf(InvalidClassException.class);
    }

    private static Object roundTrip(Object value) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(value);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            in.setObjectInputFilter(RmiServer.ARGUMENT_FILTER);
            return in.readObject();
        }
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
