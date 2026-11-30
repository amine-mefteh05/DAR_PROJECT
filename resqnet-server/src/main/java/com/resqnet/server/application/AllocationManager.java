package com.resqnet.server.application;

import static com.resqnet.server.application.Outbox.ORIGIN;

import com.resqnet.common.dto.AllocationAdvice;
import com.resqnet.common.dto.AssignmentDto;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.error.AccessDeniedException;
import com.resqnet.common.error.ConflictException;
import com.resqnet.common.error.NotFoundException;
import com.resqnet.common.error.ResqnetException;
import com.resqnet.common.messaging.EventType;
import com.resqnet.common.messaging.LiveEvent;
import com.resqnet.common.model.AssignmentStatus;
import com.resqnet.common.model.EventLevel;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.server.application.SessionRegistry.Session;
import com.resqnet.server.persistence.Database;
import com.resqnet.server.persistence.Records.AssignmentRecord;
import com.resqnet.server.persistence.Records.IncidentRecord;
import com.resqnet.server.persistence.Records.TeamRecord;
import com.resqnet.server.persistence.Repositories;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Resource allocation: the Python decision engine (CORBA) ranks the candidates, the Java server
 * validates and commits the dispatch.
 */
public final class AllocationManager {

    private final Database db;
    private final Repositories repos;
    private final MissionCoordinator missions;
    private final DecisionAdvisor engine;
    private final AdviceCache adviceCache;
    private final Journal journal;
    private final EventPublisher publisher;
    private final TriageService triage;

    public AllocationManager(Database db, Repositories repos, MissionCoordinator missions, DecisionAdvisor engine,
                             AdviceCache adviceCache, Journal journal, EventPublisher publisher, TriageService triage) {
        this.db = db;
        this.repos = repos;
        this.missions = missions;
        this.engine = engine;
        this.adviceCache = adviceCache;
        this.journal = journal;
        this.publisher = publisher;
        this.triage = triage;
    }

    public AllocationAdvice recommend(Session session, String incidentCode, int maxResults) throws ResqnetException {
        Validation.incidentCode(incidentCode);
        int limit = Math.max(1, Math.min(10, maxResults));
        IncidentDto incident = db.read(c -> repos.incidents().findByCode(c, incidentCode))
                .orElseThrow(() -> new NotFoundException("Incident " + incidentCode + " not found"));
        if (!incident.isActive()) {
            throw new ConflictException(incidentCode + " is " + incident.status().label().toLowerCase(Locale.ROOT)
                    + ": no allocation needed");
        }
        List<TeamDto> teams = db.read(c -> repos.teams().findAll(c));
        // Units without radio link cannot receive an order: the Java side filters them before asking the engine.
        List<TeamDto> reachable = teams.stream().filter(t -> t.link() == LinkStatus.ONLINE).toList();
        int unreachable = teams.size() - reachable.size();

        AllocationAdvice advice = engine.recommend(incident, reachable, limit);

        List<String> warnings = new ArrayList<>(advice.warnings());
        if (unreachable > 0) {
            warnings.add(unreachable + " team(s) without radio link were not considered.");
        }
        AllocationAdvice result = new AllocationAdvice(advice.incidentCode(), advice.recommendations(),
                advice.suggestedTeamCount(), advice.candidatesEvaluated(), advice.candidatesExcluded() + unreachable,
                warnings, advice.summary(), advice.engineComputeMillis(), advice.roundTripMillis(),
                advice.engineVersion(), advice.computedAt());
        adviceCache.put(result);
        String best = result.recommendations().isEmpty() ? "no candidate"
                : String.format(Locale.ROOT, "best %s (%.0f/100)", result.recommendations().get(0).teamCode(),
                result.recommendations().get(0).score());
        journal.log(EventLevel.INFO, "CORBA", "RECOMMENDATION", String.format(Locale.ROOT,
                "Decision engine ranked %d team(s) for %s, %s, IIOP round trip %.1f ms",
                result.candidatesEvaluated(), incidentCode, best, result.roundTripMillis()),
                session.centerCode(), incidentCode);
        return result;
    }

    public AssignmentDto dispatch(Session session, String incidentCode, String teamCode) throws ResqnetException {
        Validation.incidentCode(incidentCode);
        Validation.teamCode(teamCode);
        Outbox outbox = new Outbox();
        AssignmentDto assignment = db.inTransaction(c -> {
            IncidentRecord incident = repos.incidents().lockByCode(c, incidentCode)
                    .orElseThrow(() -> new NotFoundException("Incident " + incidentCode + " not found"));
            if (!incident.centerCode().equals(session.centerCode())) {
                throw new AccessDeniedException(incidentCode + " is handled by center " + incident.centerCode());
            }
            TeamRecord team = repos.teams().lockByCode(c, teamCode)
                    .orElseThrow(() -> new NotFoundException("Team " + teamCode + " not found"));
            if (!team.centerCode().equals(session.centerCode())) {
                throw new ConflictException(teamCode + " belongs to center " + team.centerCode()
                        + ": send a mutual-aid request instead");
            }
            return missions.dispatch(c, incident, team, session.username(), session.centerId(), false,
                    adviceCache.recommendationFor(incidentCode, teamCode).orElse(null), outbox);
        });
        outbox.flush(publisher);
        triage.requestRecompute();
        return assignment;
    }

    public AssignmentDto cancel(Session session, long assignmentId, String reason) throws ResqnetException {
        String cleanReason = Validation.optionalText(reason, 200, "Reason");
        Outbox outbox = new Outbox();
        AssignmentDto cancelled = db.inTransaction(c -> {
            AssignmentRecord found = repos.assignments().findRecord(c, assignmentId)
                    .orElseThrow(() -> new NotFoundException("Assignment #" + assignmentId + " not found"));
            IncidentRecord incident = repos.incidents().lockById(c, found.incidentId()).orElseThrow();
            IncidentManager.requireOwnCenter(session, incident);
            AssignmentRecord assignment = repos.assignments().findRecord(c, assignmentId).orElseThrow();
            if (!assignment.status().isActive()) {
                throw new ConflictException("Assignment #" + assignmentId + " is already closed");
            }
            missions.release(c, incident, assignment, AssignmentStatus.CANCELLED, session.username(),
                    cleanReason, outbox);
            // An incident left without any engaged team goes back to the dispatch queue.
            if (repos.assignments().findActiveByIncident(c, incident.id()).isEmpty()
                    && (incident.status() == IncidentStatus.DISPATCHED || incident.status() == IncidentStatus.ON_SCENE)) {
                repos.incidents().updateStatus(c, incident.id(), IncidentStatus.REPORTED);
                repos.history().insert(c, incident.id(), "STATUS_CHANGED", incident.status(),
                        IncidentStatus.REPORTED, "system", "No team engaged any more");
            } else {
                repos.incidents().touch(c, incident.id());
            }
            outbox.add(LiveEvent.of(EventType.INCIDENT_UPDATED, ORIGIN, incident.centerCode(), EventLevel.INFO,
                    incident.code() + ": " + assignment.teamCode() + " recalled",
                    repos.incidents().findById(c, incident.id()).orElseThrow()));
            outbox.add(journal.record(c, EventLevel.WARNING, "OPERATOR", "ASSIGNMENT_CANCELLED",
                    assignment.teamCode() + " recalled from " + incident.code() + " by " + session.username()
                            + (cleanReason == null ? "" : " (" + cleanReason + ")"),
                    incident.centerCode(), incident.code()));
            return repos.assignments().findById(c, assignmentId).orElseThrow();
        });
        outbox.flush(publisher);
        triage.requestRecompute();
        return cancelled;
    }

    public List<AssignmentDto> activeAssignments() throws ResqnetException {
        return db.read(c -> repos.assignments().findActive(c));
    }

    public List<IncidentPriorityDto> priorities() throws ResqnetException {
        return db.read(c -> repos.incidents().findPriorities(c));
    }
}
