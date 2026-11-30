package com.resqnet.fieldsim;

import com.resqnet.common.config.Settings;
import com.resqnet.common.dto.OperatorSession;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.jndi.JndiSupport;
import com.resqnet.common.messaging.DispatchOrder;
import com.resqnet.common.messaging.FieldReport;
import com.resqnet.common.messaging.SimulationCommand;
import com.resqnet.common.rmi.AuthService;
import com.resqnet.common.rmi.ServiceNames;
import com.resqnet.common.rmi.TeamService;
import com.resqnet.common.telemetry.HeartbeatCodec;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import javax.naming.Context;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * SIMULATION of the rescue fleet. Each simulated unit:
 * <ul>
 *   <li>sends an HMAC-signed UDP heartbeat every 2 s (position, status, battery);</li>
 *   <li>receives its dispatch orders from the JMS dispatch queue (message selector on its code);</li>
 *   <li>drives towards the incident (accelerated time) and reports ARRIVED_ON_SCENE / RETURNED_TO_BASE
 *       over the reliable JMS field-reports queue.</li>
 * </ul>
 * The fleet roster is obtained from the coordination server through RMI (services located with JNDI).
 * Console commands: {@code list}, {@code cut <CODE> [seconds]}, {@code restore <CODE>}, {@code quit}.
 */
public final class FieldSimulator implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(FieldSimulator.class);
    private static final long TICK_MILLIS = 500;

    private final Settings settings;
    private final Map<String, FieldUnit> units = new ConcurrentHashMap<>();
    private final long bootId = System.currentTimeMillis();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2, r -> {
        Thread t = new Thread(r, "field-sim");
        t.setDaemon(true);
        return t;
    });
    private final double speedFactor;
    private final Duration heartbeatInterval;
    private final Set<String> selectedUnits;
    private FieldRadio radio;
    private DatagramSocket udp;
    private InetAddress serverAddress;
    private int serverPort;
    private HeartbeatCodec codec;

    FieldSimulator(Settings settings) {
        this.settings = settings;
        this.speedFactor = settings.getDouble("resqnet.sim.speed-factor", 8);
        this.heartbeatInterval = settings.getDuration("resqnet.sim.heartbeat-interval", Duration.ofSeconds(2));
        String only = settings.get("resqnet.sim.units", "");
        this.selectedUnits = only.isBlank() ? Set.of()
                : Arrays.stream(only.split(",")).map(String::trim).collect(Collectors.toSet());
    }

    public static void main(String[] args) throws Exception {
        FieldSimulator simulator = new FieldSimulator(Settings.load("resqnet-field-sim"));
        Runtime.getRuntime().addShutdownHook(new Thread(simulator::close, "shutdown"));
        simulator.start();
        simulator.commandLoop();
        Thread.currentThread().join(); // stdin closed (e.g. running in a container): keep simulating
    }

    void start() throws Exception {
        List<TeamDto> roster = loadRosterWithRetry();
        codec = new HeartbeatCodec(settings.require("resqnet.telemetry.secret"));
        serverAddress = InetAddress.getByName(settings.get("resqnet.udp.host", "localhost"));
        serverPort = settings.getInt("resqnet.udp.port", 9876);
        udp = new DatagramSocket();

        radio = new FieldRadio(settings.require("resqnet.jms.url"), settings.get("resqnet.jms.user", "resqnet"),
                settings.require("resqnet.jms.password"));
        radio.listenForSimulationCommands(this::onSimulationCommand);
        radio.listenForFleetChanges(this::onFleetChange);
        roster.forEach(this::addUnit);

        scheduler.scheduleAtFixedRate(this::tick, TICK_MILLIS, TICK_MILLIS, TimeUnit.MILLISECONDS);
        log.info("SIMULATION: {} field unit(s) active, heartbeat every {} s to {}:{}, time x{}", units.size(),
                heartbeatInterval.toSeconds(), serverAddress.getHostAddress(), serverPort, speedFactor);
    }

    /** RMI through JNDI: the simulator authenticates as the field gateway and fetches the fleet roster. */
    private List<TeamDto> loadRosterWithRetry() throws InterruptedException {
        String host = settings.get("resqnet.rmi.host", "localhost");
        int port = settings.getInt("resqnet.rmi.registry-port", 1099);
        while (true) {
            Context jndi = null;
            try {
                jndi = JndiSupport.rmiRegistry(host, port);
                AuthService auth = JndiSupport.lookup(jndi, ServiceNames.AUTH, AuthService.class);
                TeamService teams = JndiSupport.lookup(jndi, ServiceNames.TEAMS, TeamService.class);
                OperatorSession session = auth.login(settings.get("resqnet.field.gateway.user", "field-gateway"),
                        settings.require("resqnet.field.gateway.password").toCharArray());
                List<TeamDto> roster = teams.list(session.token());
                auth.logout(session.token());
                log.info("Fleet roster received from the coordination server: {} team(s)", roster.size());
                return roster;
            } catch (Exception e) {
                log.warn("Coordination server not reachable at rmi://{}:{} ({}), retrying in 3 s", host, port,
                        e.getMessage());
                Thread.sleep(3_000);
            } finally {
                JndiSupport.closeQuietly(jndi);
            }
        }
    }

    private void addUnit(TeamDto team) {
        if (!selectedUnits.isEmpty() && !selectedUnits.contains(team.code())) {
            return;
        }
        if (units.putIfAbsent(team.code(), new FieldUnit(team)) != null) {
            return;
        }
        FieldUnit unit = units.get(team.code());
        radio.listenForOrders(team.code(), order -> onOrder(unit, order));
        long offset = ThreadLocalRandom.current().nextLong(heartbeatInterval.toMillis());
        scheduler.scheduleAtFixedRate(() -> sendHeartbeat(unit), offset, heartbeatInterval.toMillis(),
                TimeUnit.MILLISECONDS);
    }

    private void onOrder(FieldUnit unit, DispatchOrder order) {
        log.info("{} <- dispatch queue: {} {} ({})", unit.code(), order.type(), order.incidentCode(),
                order.instructions());
        unit.onOrder(order).forEach(this::report);
    }

    private void onSimulationCommand(SimulationCommand command) {
        FieldUnit unit = units.get(command.teamCode());
        if (unit == null) {
            return;
        }
        switch (command.action()) {
            case CUT_LINK -> {
                unit.cutLink(command.durationSeconds());
                log.warn("SIMULATION: radio link of {} cut{} (requested by {})", unit.code(),
                        command.durationSeconds() > 0 ? " for " + command.durationSeconds() + " s" : "",
                        command.issuedBy());
            }
            case RESTORE_LINK -> {
                unit.restoreLink();
                log.info("SIMULATION: radio link of {} restored", unit.code());
            }
        }
    }

    private void onFleetChange(TeamDto team) {
        FieldUnit unit = units.get(team.code());
        if (unit == null) {
            addUnit(team);
            log.info("New unit {} joined the simulated fleet", team.code());
        } else {
            unit.syncServiceStatus(team.status());
        }
    }

    private void tick() {
        try {
            for (FieldUnit unit : units.values()) {
                unit.tick(TICK_MILLIS / 1000.0, speedFactor).forEach(this::report);
            }
        } catch (RuntimeException e) {
            log.warn("Simulation tick failed: {}", e.toString());
        }
    }

    private void report(FieldReport report) {
        try {
            radio.send(report);
        } catch (RuntimeException e) {
            log.warn("Could not send {} for {}: {}", report.type(), report.teamCode(), e.getMessage());
        }
    }

    private void sendHeartbeat(FieldUnit unit) {
        unit.nextHeartbeat(bootId).ifPresent(hb -> {
            byte[] data = codec.encode(hb);
            try {
                udp.send(new DatagramPacket(data, data.length, serverAddress, serverPort));
            } catch (Exception e) {
                log.debug("Heartbeat of {} not sent: {}", unit.code(), e.getMessage());
            }
        });
    }

    private void commandLoop() {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                String[] parts = line.trim().split("\\s+");
                switch (parts[0].toLowerCase()) {
                    case "list" -> units.values().stream().map(FieldUnit::describe).sorted()
                            .forEach(System.out::println);
                    case "cut" -> withUnit(parts, u -> u.cutLink(parts.length > 2 ? Integer.parseInt(parts[2]) : 0));
                    case "restore" -> withUnit(parts, FieldUnit::restoreLink);
                    case "quit", "exit" -> System.exit(0);
                    case "" -> { }
                    default -> System.out.println("Commands: list | cut <CODE> [seconds] | restore <CODE> | quit");
                }
            }
        } catch (Exception e) {
            log.debug("Console input unavailable: {}", e.getMessage());
        }
    }

    private void withUnit(String[] parts, java.util.function.Consumer<FieldUnit> action) {
        FieldUnit unit = parts.length > 1 ? units.get(parts[1].toUpperCase()) : null;
        if (unit == null) {
            System.out.println("Unknown unit. Known: " + units.keySet().stream().sorted().toList());
            return;
        }
        action.accept(unit);
        System.out.println(unit.describe());
    }

    @Override
    public void close() {
        scheduler.shutdownNow();
        if (radio != null) {
            radio.close();
        }
        if (udp != null) {
            udp.close();
        }
    }
}
