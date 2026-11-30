package com.resqnet.server.application;

import static com.resqnet.server.application.Outbox.ORIGIN;

import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.error.ServiceUnavailableException;
import com.resqnet.common.messaging.EventType;
import com.resqnet.common.messaging.LiveEvent;
import com.resqnet.common.messaging.PriorityList;
import com.resqnet.common.model.EventLevel;
import com.resqnet.server.persistence.Database;
import com.resqnet.server.persistence.Repositories;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps the triage ranking of active incidents up to date by calling the decision engine (CORBA):
 * periodically (waiting time increases urgency) and shortly after every change (debounced, so a
 * burst of changes triggers a single remote call).
 */
public final class TriageService implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(TriageService.class);
    private static final long DEBOUNCE_MILLIS = 400;

    private final Database db;
    private final Repositories repos;
    private final DecisionAdvisor engine;
    private final EventPublisher publisher;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "triage");
        t.setDaemon(true);
        return t;
    });
    private final AtomicBoolean pending = new AtomicBoolean();
    private volatile boolean engineWasAvailable = true;

    public TriageService(Database db, Repositories repos, DecisionAdvisor engine, EventPublisher publisher) {
        this.db = db;
        this.repos = repos;
        this.engine = engine;
        this.publisher = publisher;
    }

    public void start(Duration period) {
        scheduler.scheduleWithFixedDelay(this::recomputeSafely, 2_000, period.toMillis(), TimeUnit.MILLISECONDS);
    }

    public void requestRecompute() {
        if (pending.compareAndSet(false, true)) {
            scheduler.schedule(() -> {
                pending.set(false);
                recomputeSafely();
            }, DEBOUNCE_MILLIS, TimeUnit.MILLISECONDS);
        }
    }

    /** Synchronous recomputation (also used by tests). */
    public List<IncidentPriorityDto> recompute() throws Exception {
        List<IncidentDto> active = db.read(c -> repos.incidents().find(c, true, 500));
        List<IncidentPriorityDto> priorities = active.isEmpty() ? List.of() : engine.prioritize(active);
        db.inTransaction(c -> {
            repos.incidents().updatePriorities(c, priorities);
            return null;
        });
        publisher.publish(LiveEvent.of(EventType.PRIORITIES_UPDATED, ORIGIN, null, EventLevel.INFO,
                "Triage updated for " + priorities.size() + " active incident(s)", new PriorityList(priorities)));
        return priorities;
    }

    private void recomputeSafely() {
        try {
            recompute();
            if (!engineWasAvailable) {
                log.info("Triage available again");
            }
            engineWasAvailable = true;
        } catch (ServiceUnavailableException e) {
            if (engineWasAvailable) {
                log.warn("Triage suspended: {}", e.getMessage());
            }
            engineWasAvailable = false;
        } catch (Exception e) {
            log.warn("Triage failed: {}", e.toString());
        }
    }

    @Override
    public void close() {
        scheduler.shutdownNow();
    }
}
