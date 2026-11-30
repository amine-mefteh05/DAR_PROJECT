import com.resqnet.common.dto.AgentLinkDto;
import com.resqnet.common.dto.AllocationAdvice;
import com.resqnet.common.dto.AssignmentDto;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.NewIncidentRequest;
import com.resqnet.common.dto.ServiceHealth;
import com.resqnet.common.dto.SystemEventDto;
import com.resqnet.common.dto.TeamRecommendation;
import com.resqnet.common.jndi.JmsNames;
import com.resqnet.common.jndi.JndiSupport;
import com.resqnet.common.messaging.EventType;
import com.resqnet.common.messaging.JsonCodec;
import com.resqnet.common.messaging.LiveEvent;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.HealthState;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.Severity;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.common.rmi.AllocationService;
import com.resqnet.common.rmi.AuthService;
import com.resqnet.common.rmi.IncidentService;
import com.resqnet.common.rmi.MonitoringService;
import com.resqnet.common.rmi.ServiceNames;
import com.resqnet.common.rmi.TeamService;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.Destination;
import jakarta.jms.JMSContext;
import jakarta.jms.TextMessage;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Predicate;
import javax.naming.Context;

/**
 * End-to-end check of a running RESQNET stack. It plays the demo narrative through the real distributed
 * interfaces and stops with exit code 1 at the first unmet expectation:
 * RMI (JNDI lookup) -> report -> CORBA advice computed by the Python engine -> dispatch -> JMS order to the unit
 * -> UDP telemetry -> JMS field report "on scene" -> simulated radio failure detected over UDP -> restore
 * -> resolve -> unit back at base -> health of every service.
 *
 * <p>Run it with {@code scripts/e2e-check.ps1} (or {@code .sh}) once the stack is up. It leaves one resolved
 * incident in the data: run {@code reset-demo} before recording a demonstration.
 */
public class EndToEndCheck {

    private static final Queue<LiveEvent> EVENTS = new ConcurrentLinkedQueue<>();
    private static final long START = System.nanoTime();
    private static int step;

    public static void main(String[] args) throws Exception {
        String host = env("RESQNET_RMI_HOST", "localhost");
        System.out.println("RESQNET end-to-end check against rmi://" + host + ":1099");

        Context rmi = JndiSupport.rmiRegistry(host, 1099);
        AuthService auth = JndiSupport.lookup(rmi, ServiceNames.AUTH, AuthService.class);
        IncidentService incidents = JndiSupport.lookup(rmi, ServiceNames.INCIDENTS, IncidentService.class);
        TeamService teams = JndiSupport.lookup(rmi, ServiceNames.TEAMS, TeamService.class);
        AllocationService allocation = JndiSupport.lookup(rmi, ServiceNames.ALLOCATION, AllocationService.class);
        MonitoringService monitoring = JndiSupport.lookup(rmi, ServiceNames.MONITORING, MonitoringService.class);
        String token = auth.login("tunis.dispatch", "resqnet2026".toCharArray()).token();
        pass("RMI", "signed in as tunis.dispatch; remote services looked up through JNDI");

        Context jndi = JndiSupport.messaging(System.getenv("RESQNET_JMS_URL"));
        ConnectionFactory factory = JndiSupport.lookup(jndi, JmsNames.CONNECTION_FACTORY, ConnectionFactory.class);
        JMSContext jms = factory.createContext(env("RESQNET_JMS_USER", "resqnet"),
                env("RESQNET_JMS_PASSWORD", "resqnet-dev-password"));
        for (String topic : List.of(JmsNames.TOPIC_INCIDENTS, JmsNames.TOPIC_ASSIGNMENTS, JmsNames.TOPIC_ALERTS)) {
            jms.createContext(JMSContext.AUTO_ACKNOWLEDGE)
                    .createConsumer(JndiSupport.lookup(jndi, topic, Destination.class))
                    .setMessageListener(message -> {
                        try {
                            EVENTS.add(JsonCodec.fromJson(((TextMessage) message).getText(), LiveEvent.class));
                        } catch (Exception e) {
                            System.err.println("Unreadable JMS message: " + e);
                        }
                    });
        }
        pass("JMS", "subscribed to the incident, assignment and alert topics (JNDI lookups)");

        IncidentDto incident = incidents.report(token, new NewIncidentRequest("Apartment fire, residents trapped",
                IncidentCategory.FIRE, Severity.CRITICAL, "Reported by the end-to-end check", "Le Bardo",
                new GeoPoint(36.8092, 10.1340), 6));
        String code = incident.code();
        expect(incident.status() == IncidentStatus.REPORTED, code + " should be REPORTED, was " + incident.status());
        awaitEvent(EventType.INCIDENT_CREATED, e -> e.payloadAs(IncidentDto.class).code().equals(code),
                "INCIDENT_CREATED for " + code);
        pass("RMI+JMS", "reported " + code + "; INCIDENT_CREATED received on the incidents topic");

        AllocationAdvice advice = allocation.recommend(token, code, 4);
        TeamRecommendation best = advice.recommendations().stream().filter(r -> !r.crossCenter()).findFirst()
                .orElse(null);
        expect(best != null, "the decision engine should recommend a team of the incident's center");
        pass("CORBA", String.format(Locale.ROOT,
                "Python engine ranked %s first (%.1f/100) among %d candidates; engine %.2f ms, IIOP round trip %.2f ms",
                best.teamCode(), best.score(), advice.candidatesEvaluated(), advice.engineComputeMillis(),
                advice.roundTripMillis()));

        String team = best.teamCode();
        AssignmentDto assignment = allocation.dispatch(token, code, team);
        awaitEvent(EventType.ASSIGNMENT_CREATED, e -> e.payloadAs(AssignmentDto.class).id() == assignment.id(),
                "ASSIGNMENT_CREATED #" + assignment.id());
        pass("RMI+JMS", "dispatched " + team + " (assignment #" + assignment.id()
                + "); validated by the Java server, order sent on the dispatch queue");

        long since = System.nanoTime();
        await(() -> teams.get(token, team).status() == TeamStatus.ON_SCENE, 150, team + " should reach the scene");
        IncidentStatus status = incidents.details(token, code).incident().status();
        expect(status == IncidentStatus.ON_SCENE, code + " should be ON_SCENE, was " + status);
        pass("JMS+UDP", String.format(Locale.ROOT, "%s drove to the scene in %d s (%d UDP heartbeats received) and"
                + " reported its arrival over JMS", team, seconds(since), link(monitoring, token, team).packetsReceived()));

        String unit = "AMB-02";
        expect(link(monitoring, token, unit).link() == LinkStatus.ONLINE, unit + " should be online before the cut");
        monitoring.simulateLinkFailure(token, unit, 0);
        since = System.nanoTime();
        await(() -> link(monitoring, token, unit).link() == LinkStatus.LOST, 30, unit + " should be declared LOST");
        long detection = seconds(since);
        awaitEvent(EventType.ALERT, e -> {
            SystemEventDto entry = e.payloadAs(SystemEventDto.class);
            return "LINK_LOST".equals(entry.type()) && unit.equals(entry.refCode());
        }, "LINK_LOST alert for " + unit);
        pass("UDP", "SIMULATION: radio of " + unit + " cut; declared LOST " + detection
                + " s later (8 s heartbeat timeout), alert broadcast over JMS");

        monitoring.restoreLink(token, unit);
        await(() -> link(monitoring, token, unit).link() == LinkStatus.ONLINE, 30, unit + " should come back ONLINE");
        AgentLinkDto restored = link(monitoring, token, unit);
        expect(restored.packetsMissed() > 0, "the sequence gap should be counted as missed heartbeats");
        pass("UDP", unit + " back online; " + restored.packetsMissed()
                + " missed heartbeat(s) measured from the sequence numbers");

        incidents.changeStatus(token, code, IncidentStatus.RESOLVED, "End-to-end check completed");
        since = System.nanoTime();
        await(() -> teams.get(token, team).status() == TeamStatus.AVAILABLE, 180, team + " should return to base");
        pass("RMI+JMS", code + " resolved; " + team + " drove back and is available again after " + seconds(since) + " s");

        for (ServiceHealth health : monitoring.systemStatus(token).services()) {
            boolean ok = health.state() == HealthState.UP
                    || (health.id().equals("telemetry") && health.state() == HealthState.DEGRADED);
            expect(ok, health.name() + " is " + health.state() + " (" + health.detail() + ")");
        }
        pass("Health", "PostgreSQL, Artemis, decision engine, RMI registry and UDP telemetry probes are healthy");

        jms.close();
        System.out.printf(Locale.ROOT, "END-TO-END CHECK PASSED in %d s (%d live events received over JMS)%n",
                seconds(START), EVENTS.size());
        System.exit(0);
    }

    @FunctionalInterface
    private interface Condition {
        boolean holds() throws Exception;
    }

    private static void await(Condition condition, int timeoutSeconds, String what) throws Exception {
        long deadline = System.nanoTime() + timeoutSeconds * 1_000_000_000L;
        while (!condition.holds()) {
            if (System.nanoTime() > deadline) {
                fail(what + " (not observed within " + timeoutSeconds + " s)");
            }
            Thread.sleep(500);
        }
    }

    private static void awaitEvent(EventType type, Predicate<LiveEvent> match, String what) throws Exception {
        await(() -> EVENTS.stream().anyMatch(e -> e.type() == type && match.test(e)), 10, what + " over JMS");
    }

    private static AgentLinkDto link(MonitoringService monitoring, String token, String team) throws Exception {
        return monitoring.agentLinks(token).stream().filter(l -> l.teamCode().equals(team)).findFirst()
                .orElseThrow(() -> new IllegalStateException("No telemetry link registered for " + team));
    }

    private static void pass(String channel, String message) {
        System.out.printf(Locale.ROOT, "[%2d] %-8s %s%n", ++step, channel, message);
    }

    private static void expect(boolean condition, String message) {
        if (!condition) {
            fail(message);
        }
    }

    private static void fail(String message) {
        System.out.println("FAILED: " + message);
        System.exit(1);
    }

    private static long seconds(long since) {
        return (System.nanoTime() - since) / 1_000_000_000L;
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
