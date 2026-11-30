package com.resqnet.server.application;

import static com.resqnet.server.application.Outbox.ORIGIN;

import com.resqnet.common.dto.NewTeamRequest;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.error.AccessDeniedException;
import com.resqnet.common.error.ConflictException;
import com.resqnet.common.error.NotFoundException;
import com.resqnet.common.error.ResqnetException;
import com.resqnet.common.messaging.EventType;
import com.resqnet.common.messaging.FieldReport;
import com.resqnet.common.messaging.LiveEvent;
import com.resqnet.common.messaging.TelemetryUpdate;
import com.resqnet.common.model.EventLevel;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.OperatorRole;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.common.telemetry.Heartbeat;
import com.resqnet.server.application.SessionRegistry.Session;
import com.resqnet.server.persistence.Database;
import com.resqnet.server.persistence.Records.TeamRecord;
import com.resqnet.server.persistence.Repositories;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Fleet management, reliable field reports (JMS) and telemetry/link events (UDP). */
public final class TeamManager implements TelemetryListener, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(TeamManager.class);
    private static final Duration POSITION_PERSIST_INTERVAL = Duration.ofSeconds(5);

    private final Database db;
    private final Repositories repos;
    private final MissionCoordinator missions;
    private final Journal journal;
    private final EventPublisher publisher;
    private final TriageService triage;
    private final Map<String, Instant> lastPersisted = new ConcurrentHashMap<>();
    /** Telemetry persistence runs off the UDP threads: a slow database never delays heartbeat processing. */
    private final ExecutorService telemetryWriter = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(2_000), r -> {
                Thread t = new Thread(r, "telemetry-writer");
                t.setDaemon(true);
                return t;
            }, new ThreadPoolExecutor.DiscardOldestPolicy());

    public TeamManager(Database db, Repositories repos, MissionCoordinator missions, Journal journal,
                       EventPublisher publisher, TriageService triage) {
        this.db = db;
        this.repos = repos;
        this.missions = missions;
        this.journal = journal;
        this.publisher = publisher;
        this.triage = triage;
    }

    public List<TeamDto> list() throws ResqnetException {
        return db.read(c -> repos.teams().findAll(c));
    }

    public TeamDto get(String teamCode) throws ResqnetException {
        Validation.teamCode(teamCode);
        return db.read(c -> repos.teams().findByCode(c, teamCode))
                .orElseThrow(() -> new NotFoundException("Team " + teamCode + " not found"));
    }

    public TeamDto create(Session session, NewTeamRequest request) throws ResqnetException {
        requireSupervisor(session);
        Validation.team(request);
        String centerCode = request.centerCode() == null ? session.centerCode() : request.centerCode();
        if (!centerCode.equals(session.centerCode())) {
            throw new AccessDeniedException("Supervisors can only register teams of their own center");
        }
        Outbox outbox = new Outbox();
        TeamDto created = db.inTransaction(c -> {
            repos.teams().insert(c, request, session.centerId());
            TeamDto dto = repos.teams().findByCode(c, request.code()).orElseThrow();
            outbox.add(LiveEvent.of(EventType.TEAM_CREATED, ORIGIN, centerCode, EventLevel.INFO,
                    dto.code() + " registered at " + centerCode, dto));
            outbox.add(journal.record(c, EventLevel.INFO, "OPERATOR", "TEAM_CREATED",
                    "Team " + dto.code() + " (" + dto.type().label() + ") registered by " + session.username(),
                    centerCode, dto.code()));
            return dto;
        });
        outbox.flush(publisher);
        return created;
    }

    public TeamDto setInService(Session session, String teamCode, boolean inService, String reason)
            throws ResqnetException {
        requireSupervisor(session);
        Validation.teamCode(teamCode);
        String cleanReason = Validation.optionalText(reason, 200, "Reason");
        Outbox outbox = new Outbox();
        TeamDto updated = db.inTransaction(c -> {
            TeamRecord team = repos.teams().lockByCode(c, teamCode)
                    .orElseThrow(() -> new NotFoundException("Team " + teamCode + " not found"));
            if (!team.centerCode().equals(session.centerCode())) {
                throw new AccessDeniedException(teamCode + " belongs to center " + team.centerCode());
            }
            if (inService) {
                if (team.status() != TeamStatus.OUT_OF_SERVICE) {
                    throw new ConflictException(teamCode + " is already in service");
                }
                repos.teams().updateStatus(c, team.id(), TeamStatus.AVAILABLE);
            } else {
                if (!team.status().isDispatchable()) {
                    throw new ConflictException(teamCode + " is " + team.status().label().toLowerCase(Locale.ROOT)
                            + ": recall it before taking it out of service");
                }
                repos.teams().updateStatus(c, team.id(), TeamStatus.OUT_OF_SERVICE);
            }
            TeamDto dto = repos.teams().findByCode(c, teamCode).orElseThrow();
            String text = teamCode + (inService ? " back in service" : " taken out of service")
                    + (cleanReason == null ? "" : " (" + cleanReason + ")");
            outbox.add(LiveEvent.of(EventType.TEAM_UPDATED, ORIGIN, team.centerCode(), EventLevel.INFO, text, dto));
            outbox.add(journal.record(c, inService ? EventLevel.INFO : EventLevel.WARNING, "OPERATOR",
                    "TEAM_SERVICE", text + " by " + session.username(), team.centerCode(), teamCode));
            return dto;
        });
        outbox.flush(publisher);
        return updated;
    }

    /**
     * Reliable report received on the field-reports queue. Called on the JMS listener thread inside a
     * transacted JMS session: an exception triggers a redelivery of the message.
     */
    public void handleFieldReport(FieldReport report) throws ResqnetException {
        Outbox outbox = new Outbox();
        boolean applied = db.inTransaction(c -> switch (report.type()) {
            case ORDER_ACKNOWLEDGED -> {
                if (report.assignmentId() == null) {
                    yield false;
                }
                var assignment = repos.assignments().findRecord(c, report.assignmentId());
                if (assignment.isEmpty()) {
                    yield false;
                }
                repos.history().insert(c, assignment.get().incidentId(), "ORDER_ACKNOWLEDGED", null, null,
                        report.teamCode(), report.teamCode() + " acknowledged the dispatch order");
                yield true;
            }
            case ARRIVED_ON_SCENE -> report.assignmentId() != null
                    && missions.arrived(c, report.assignmentId(), report.teamCode(), outbox);
            case RETURNED_TO_BASE -> missions.returnedToBase(c, report.teamCode(), outbox);
        });
        outbox.flush(publisher);
        if (applied && report.type() == FieldReport.ReportType.ARRIVED_ON_SCENE) {
            triage.requestRecompute();
        }
        log.debug("Field report {} from {} {}", report.type(), report.teamCode(), applied ? "applied" : "ignored");
    }

    @Override
    public void onHeartbeat(Heartbeat hb, Instant receivedAt) {
        GeoPoint position = new GeoPoint(hb.latitude(), hb.longitude());
        publisher.publish(LiveEvent.of(EventType.TEAM_TELEMETRY, ORIGIN, null, EventLevel.INFO, null,
                new TelemetryUpdate(hb.teamCode(), position, hb.status(), hb.speedKmh(), hb.headingDeg(),
                        hb.batteryPercent(), LinkStatus.ONLINE, receivedAt)));
        Instant last = lastPersisted.get(hb.teamCode());
        if (last == null || Duration.between(last, receivedAt).compareTo(POSITION_PERSIST_INTERVAL) >= 0) {
            lastPersisted.put(hb.teamCode(), receivedAt);
            telemetryWriter.execute(() -> {
                try {
                    db.inTransaction(c -> {
                        repos.teams().updatePosition(c, hb.teamCode(), position, receivedAt);
                        return null;
                    });
                } catch (Exception e) {
                    log.debug("Position of {} not persisted: {}", hb.teamCode(), e.getMessage());
                }
            });
        }
    }

    @Override
    public void onLinkUp(String teamCode, LinkStatus previous, Instant at) {
        telemetryWriter.execute(() -> {
            try {
                Outbox outbox = new Outbox();
                db.inTransaction(c -> {
                    repos.teams().updateLink(c, teamCode, LinkStatus.ONLINE, at);
                    TeamDto team = repos.teams().findByCode(c, teamCode).orElseThrow();
                    outbox.add(LiveEvent.of(EventType.TEAM_UPDATED, ORIGIN, team.centerCode(), EventLevel.INFO,
                            teamCode + " radio link " + (previous == LinkStatus.LOST ? "restored" : "established"),
                            team));
                    if (previous == LinkStatus.LOST) {
                        outbox.add(journal.record(c, EventLevel.INFO, "UDP", "LINK_RESTORED",
                                teamCode + " radio link restored", team.centerCode(), teamCode));
                    }
                    return null;
                });
                outbox.flush(publisher);
            } catch (Exception e) {
                log.warn("Link-up of {} not recorded: {}", teamCode, e.getMessage());
            }
        });
    }

    @Override
    public void onLinkLost(String teamCode, Instant lastSeen, Duration silence) {
        telemetryWriter.execute(() -> {
            try {
                Outbox outbox = new Outbox();
                db.inTransaction(c -> {
                    repos.teams().updateLink(c, teamCode, LinkStatus.LOST, null);
                    TeamDto team = repos.teams().findByCode(c, teamCode).orElseThrow();
                    boolean onMission = team.status().isEngaged();
                    String message = teamCode + " lost radio contact (no heartbeat for " + silence.toSeconds() + " s)"
                            + (onMission ? " while " + team.status().label().toLowerCase(Locale.ROOT) + " on "
                            + team.activeIncidentCode() : "");
                    outbox.add(LiveEvent.of(EventType.TEAM_UPDATED, ORIGIN, team.centerCode(),
                            onMission ? EventLevel.CRITICAL : EventLevel.WARNING, message, team));
                    outbox.add(journal.record(c, onMission ? EventLevel.CRITICAL : EventLevel.WARNING, "UDP",
                            "LINK_LOST", message, team.centerCode(), teamCode));
                    return null;
                });
                outbox.flush(publisher);
            } catch (Exception e) {
                log.warn("Link loss of {} not recorded: {}", teamCode, e.getMessage());
            }
        });
    }

    private static void requireSupervisor(Session session) throws AccessDeniedException {
        if (session.role() != OperatorRole.SUPERVISOR) {
            throw new AccessDeniedException("Only supervisors can manage the fleet");
        }
    }

    @Override
    public void close() {
        telemetryWriter.shutdown();
    }
}
