package com.resqnet.server.monitoring;

import com.resqnet.common.dto.ServiceHealth;
import com.resqnet.common.model.HealthState;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Periodically probes every distributed dependency (database, broker, decision engine, RMI registry,
 * UDP channel) and reports state transitions through a callback.
 */
public final class HealthMonitor implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(HealthMonitor.class);

    public record ProbeResult(HealthState state, String detail) {

        public static ProbeResult up(String detail) {
            return new ProbeResult(HealthState.UP, detail);
        }

        public static ProbeResult degraded(String detail) {
            return new ProbeResult(HealthState.DEGRADED, detail);
        }

        public static ProbeResult down(String detail) {
            return new ProbeResult(HealthState.DOWN, detail);
        }
    }

    @FunctionalInterface
    public interface Check {
        ProbeResult run() throws Exception;
    }

    private record Probe(String id, String name, String technology, String endpoint, Check check) {
    }

    private final List<Probe> probes = new CopyOnWriteArrayList<>();
    private final Map<String, ServiceHealth> current = new ConcurrentHashMap<>();
    private final BiConsumer<ServiceHealth, ServiceHealth> onTransition;
    private final Clock clock;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "health-monitor");
        t.setDaemon(true);
        return t;
    });

    /** @param onTransition called with (previous, current) when a service changes state */
    public HealthMonitor(Clock clock, BiConsumer<ServiceHealth, ServiceHealth> onTransition) {
        this.clock = clock;
        this.onTransition = onTransition;
    }

    public void register(String id, String name, String technology, String endpoint, Check check) {
        probes.add(new Probe(id, name, technology, endpoint, check));
        Instant now = clock.instant();
        current.put(id, new ServiceHealth(id, name, technology, HealthState.UNKNOWN, endpoint, null,
                "Not probed yet", now, now));
    }

    public void start(Duration interval) {
        scheduler.scheduleWithFixedDelay(this::runOnce, 0, interval.toMillis(), TimeUnit.MILLISECONDS);
    }

    public void runOnce() {
        for (Probe probe : probes) {
            long start = System.nanoTime();
            ProbeResult result;
            try {
                result = probe.check().run();
            } catch (Exception e) {
                result = ProbeResult.down(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            }
            double latency = (System.nanoTime() - start) / 1_000_000.0;
            Instant now = clock.instant();
            ServiceHealth previous = current.get(probe.id());
            Instant since = previous != null && previous.state() == result.state() ? previous.since() : now;
            ServiceHealth health = new ServiceHealth(probe.id(), probe.name(), probe.technology(), result.state(),
                    probe.endpoint(), result.state() == HealthState.DOWN ? null : Math.round(latency * 100) / 100.0,
                    result.detail(), now, since);
            current.put(probe.id(), health);
            if (previous != null && previous.state() != health.state()) {
                log.info("{} is now {} ({})", probe.name(), health.state(), health.detail());
                try {
                    onTransition.accept(previous, health);
                } catch (RuntimeException e) {
                    log.warn("Health transition callback failed: {}", e.toString());
                }
            }
        }
    }

    public List<ServiceHealth> snapshot() {
        List<ServiceHealth> result = new ArrayList<>();
        for (Probe probe : probes) {
            result.add(current.get(probe.id()));
        }
        return result;
    }

    @Override
    public void close() {
        scheduler.shutdownNow();
    }
}
