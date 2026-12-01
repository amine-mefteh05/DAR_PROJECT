package com.resqnet.server;

import static com.resqnet.common.model.HealthState.DOWN;

import com.resqnet.common.config.Settings;
import com.resqnet.common.dto.ServiceHealth;
import com.resqnet.common.dto.TelemetryStats;
import com.resqnet.common.messaging.EventType;
import com.resqnet.common.messaging.LiveEvent;
import com.resqnet.common.messaging.ServerPulse;
import com.resqnet.common.model.EventLevel;
import com.resqnet.common.model.HealthState;
import com.resqnet.common.telemetry.HeartbeatCodec;
import com.resqnet.server.application.AdviceCache;
import com.resqnet.server.application.AllocationManager;
import com.resqnet.server.application.AuthManager;
import com.resqnet.server.application.CoordinationManager;
import com.resqnet.server.application.IncidentManager;
import com.resqnet.server.application.Journal;
import com.resqnet.server.application.MissionCoordinator;
import com.resqnet.server.application.MonitoringManager;
import com.resqnet.server.application.SessionRegistry;
import com.resqnet.server.application.TeamManager;
import com.resqnet.server.application.TriageService;
import com.resqnet.server.distributed.corba.DecisionEngineClient;
import com.resqnet.server.distributed.jms.JmsGateway;
import com.resqnet.server.distributed.rmi.RemoteServices;
import com.resqnet.server.distributed.rmi.RmiServer;
import com.resqnet.server.distributed.udp.AgentLinkRegistry;
import com.resqnet.server.distributed.udp.HeartbeatReceiver;
import com.resqnet.server.monitoring.HealthMonitor;
import com.resqnet.server.monitoring.HealthMonitor.ProbeResult;
import com.resqnet.server.monitoring.Metrics;
import com.resqnet.server.persistence.Database;
import com.resqnet.server.persistence.Repositories;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * RESQNET coordination server: composition root (manual dependency injection) and lifecycle.
 *
 * <pre>
 *   JavaFX consoles --RMI-->  [ RMI services ] --> application layer --> PostgreSQL (JDBC)
 *                    <--JMS--  [ JMS gateway  ] <-- events (topics), dispatch orders (queue)
 *   field units    --UDP-->  [ heartbeat monitor ]        field reports (queue) --JMS-->
 *                             [ CORBA client ] --IIOP--> Python decision engine
 * </pre>
 */
public final class ResqnetServer implements AutoCloseable {

    public static final String VERSION = com.resqnet.common.config.Version.current();
    private static final Logger log = LoggerFactory.getLogger(ResqnetServer.class);

    private final ServerConfig config;
    private final Clock clock = Clock.systemUTC();
    private final Instant startedAt = clock.instant();
    private final Metrics metrics = new Metrics();
    private final Deque<AutoCloseable> closeables = new ArrayDeque<>();
    private final CountDownLatch stopped = new CountDownLatch(1);
    private final ScheduledExecutorService housekeeping = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "housekeeping");
        t.setDaemon(true);
        return t;
    });

    public ResqnetServer(ServerConfig config) {
        this.config = config;
    }

    public static void main(String[] args) throws Exception {
        ServerConfig config = ServerConfig.load(Settings.load("resqnet-server"));
        ResqnetServer server = new ResqnetServer(config);
        Runtime.getRuntime().addShutdownHook(new Thread(server::close, "shutdown"));
        try {
            server.start();
        } catch (Exception e) {
            log.error("Coordination server failed to start", e);
            server.close();
            System.exit(1);
        }
        server.stopped.await();
    }

    public void start() throws Exception {
        log.info("Starting RESQNET coordination server {} with {}", VERSION, config);

        // 1. Persistence
        Database db = Database.connect(config.dbUrl(), config.dbUser(), config.dbPassword(), config.dbPoolSize(),
                Duration.ofSeconds(60));
        closeables.push(db);
        db.migrate(config.demoData());
        Repositories repos = Repositories.create();
        db.inTransaction(c -> repos.teams().resetLinks(c));

        // 2. Messaging (JMS through JNDI) and CORBA client
        JmsGateway jms = new JmsGateway(config.jmsUrl(), config.jmsUser(), config.jmsPassword(), metrics);
        closeables.push(jms);
        DecisionEngineClient engine = new DecisionEngineClient(config.engineHost(), config.enginePort(),
                config.engineTimeout(), metrics);
        closeables.push(engine);

        // 3. Application layer
        Journal journal = new Journal(db, repos.events(), jms);
        SessionRegistry sessions = new SessionRegistry(config.sessionTtl(), clock);
        TriageService triage = new TriageService(db, repos, engine, jms);
        closeables.push(triage);
        MissionCoordinator missions = new MissionCoordinator(repos, journal, clock);
        TeamManager teams = new TeamManager(db, repos, missions, journal, jms, triage);
        closeables.push(teams);
        IncidentManager incidents = new IncidentManager(db, repos, missions, journal, jms, triage);
        AllocationManager allocation = new AllocationManager(db, repos, missions, engine, new AdviceCache(clock),
                journal, jms, triage);
        CoordinationManager coordination = new CoordinationManager(db, repos, missions, sessions, journal, jms, triage);
        AuthManager auth = new AuthManager(db, repos, sessions, journal, clock);

        // 4. UDP heartbeat monitoring
        AgentLinkRegistry links = new AgentLinkRegistry(teams, metrics, clock, config.heartbeatTimeout());
        links.registerUnits(db.read(c -> repos.teams().allCodes(c)));
        HeartbeatReceiver receiver = new HeartbeatReceiver(config.udpPort(),
                new HeartbeatCodec(config.telemetrySecret()), links);
        closeables.push(receiver);

        // 5. Health monitoring
        HealthMonitor health = new HealthMonitor(clock, (previous, current) -> onHealthChange(journal, jms, previous, current));
        closeables.push(health);
        MonitoringManager monitoring = new MonitoringManager(db, repos, health, links, metrics, sessions, journal,
                jms, clock, startedAt);

        // 6. Start the distributed endpoints
        jms.start(teams::handleFieldReport);
        receiver.start(Duration.ofSeconds(1));
        RmiServer rmi = new RmiServer(config.rmiHostname(), config.rmiRegistryPort(), config.rmiObjectPort());
        closeables.push(rmi);
        rmi.start(RemoteServices.create(new RemoteServices.Managers(auth, incidents, teams, allocation,
                coordination, monitoring, sessions, metrics, VERSION, startedAt,
                code -> links.registerUnits(List.of(code)))));

        registerProbes(health, db, jms, engine, rmi, receiver, links);
        health.start(config.healthInterval());
        triage.start(config.triageInterval());
        housekeeping.scheduleAtFixedRate(() -> jms.publish(LiveEvent.of(EventType.SERVER_PULSE, "coordination-server",
                null, EventLevel.INFO, null, new ServerPulse(clock.instant(), startedAt, sessions.operatorsOnline(),
                        links.stats().unitsOnline(), metrics.jmsPublished.sum()))), 2, 5, TimeUnit.SECONDS);
        housekeeping.scheduleAtFixedRate(sessions::purgeExpired, 10, 10, TimeUnit.MINUTES);

        journal.log(EventLevel.INFO, "SERVER", "SERVER_STARTED", "Coordination server " + VERSION
                + " started (RMI " + config.rmiRegistryPort() + ", UDP " + receiver.port() + ")", null, null);
        log.info("RESQNET coordination server ready: RMI {}, UDP {}, CORBA engine {}, JMS {}",
                rmi.endpoint(), receiver.port(), engine.endpoint(), jms.brokerUrl());
    }

    private void registerProbes(HealthMonitor health, Database db, JmsGateway jms, DecisionEngineClient engine,
                                RmiServer rmi, HeartbeatReceiver receiver, AgentLinkRegistry links) {
        health.register("database", "PostgreSQL database", "JDBC", config.dbUrl(), () -> {
            String version = db.read(c -> {
                try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SHOW server_version")) {
                    rs.next();
                    return rs.getString(1);
                }
            });
            return ProbeResult.up("PostgreSQL " + version.split(" ")[0] + ", " + db.poolStatus());
        });
        health.register("messaging", "ActiveMQ Artemis broker", "JMS / JNDI", jms.brokerUrl(), () -> {
            if (!jms.isConnected()) {
                return jms.lastError() == null ? ProbeResult.degraded("Connecting to the broker")
                        : ProbeResult.down("Disconnected: " + jms.lastError());
            }
            Instant last = jms.lastLoopback();
            if (last == null || last.isBefore(clock.instant().minusSeconds(20))) {
                return ProbeResult.degraded("Connected, waiting for loopback message");
            }
            return ProbeResult.up(String.format(Locale.ROOT, "Loopback %.1f ms, %d published, %d queued",
                    jms.loopbackMillis(), metrics.jmsPublished.sum(), jms.pendingMessages()));
        });
        health.register("decision-engine", "Decision engine (Python)", "CORBA / IIOP", engine.endpoint(), () -> {
            var info = engine.status();
            return ProbeResult.up(info.runtime() + ", " + info.decisionsServed() + " decisions served");
        });
        health.register("rmi", "RMI service registry", "Java RMI / JNDI", rmi.endpoint(),
                () -> ProbeResult.up(rmi.boundServices() + " services bound"));
        health.register("telemetry", "Field telemetry", "UDP", "udp://0.0.0.0:" + receiver.port(), () -> {
            if (!receiver.isRunning()) {
                return ProbeResult.down("Receiver stopped");
            }
            TelemetryStats stats = links.stats();
            String detail = stats.unitsOnline() + " unit(s) online, " + stats.unitsLost() + " lost, "
                    + stats.packetsRejected() + " datagram(s) rejected";
            if (stats.unitsOnline() == 0) {
                return ProbeResult.degraded("No field unit online yet; " + detail);
            }
            return stats.unitsLost() > 0 ? ProbeResult.degraded(detail) : ProbeResult.up(detail);
        });
    }

    private void onHealthChange(Journal journal, JmsGateway jms, ServiceHealth previous, ServiceHealth current) {
        jms.publish(LiveEvent.of(EventType.SERVICE_HEALTH, "coordination-server", null,
                current.state() == DOWN ? EventLevel.CRITICAL : EventLevel.INFO,
                current.name() + " is " + current.state(), current));
        boolean startupNoise = previous.state() == HealthState.UNKNOWN && current.state() != DOWN;
        if (!startupNoise) {
            EventLevel level = switch (current.state()) {
                case DOWN -> EventLevel.CRITICAL;
                case DEGRADED -> EventLevel.WARNING;
                default -> EventLevel.INFO;
            };
            journal.log(level, sourceOf(current.id()), "SERVICE_" + current.state(),
                    current.name() + " is " + current.state() + ": " + current.detail(), null, null);
        }
    }

    private static String sourceOf(String serviceId) {
        return switch (serviceId) {
            case "database" -> "DATABASE";
            case "messaging" -> "JMS";
            case "decision-engine" -> "CORBA";
            case "rmi" -> "RMI";
            case "telemetry" -> "UDP";
            default -> "SERVER";
        };
    }

    @Override
    public void close() {
        if (stopped.getCount() == 0) {
            return;
        }
        log.info("Stopping RESQNET coordination server");
        housekeeping.shutdownNow();
        while (!closeables.isEmpty()) {
            AutoCloseable resource = closeables.pop();
            try {
                resource.close();
            } catch (Exception e) {
                log.warn("Error while closing {}: {}", resource.getClass().getSimpleName(), e.toString());
            }
        }
        stopped.countDown();
    }
}
