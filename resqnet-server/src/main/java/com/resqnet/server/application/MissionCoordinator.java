package com.resqnet.server.application;

import static com.resqnet.server.application.Outbox.ORIGIN;

import com.resqnet.common.dto.AssignmentDto;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.TeamRecommendation;
import com.resqnet.common.error.ConflictException;
import com.resqnet.common.messaging.DispatchOrder;
import com.resqnet.common.messaging.EventType;
import com.resqnet.common.messaging.LiveEvent;
import com.resqnet.common.model.AssignmentStatus;
import com.resqnet.common.model.EventLevel;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.server.persistence.AssignmentRepository.NewAssignment;
import com.resqnet.server.persistence.Records.AssignmentRecord;
import com.resqnet.server.persistence.Records.IncidentRecord;
import com.resqnet.server.persistence.Records.TeamRecord;
import com.resqnet.server.persistence.Repositories;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.util.Locale;
import java.util.Optional;

/**
 * Mission state machine shared by every use case (dispatch, mutual aid, field reports, incident closure).
 * Must be called inside a transaction. Lock order is always incident first, then team, which rules out
 * deadlocks between concurrent operations.
 */
public final class MissionCoordinator {

    private final Repositories repos;
    private final Journal journal;
    private final Clock clock;

    public MissionCoordinator(Repositories repos, Journal journal, Clock clock) {
        this.repos = repos;
        this.journal = journal;
        this.clock = clock;
    }

    /**
     * Java-side validation and commit of a dispatch. The decision engine only advises: availability,
     * reachability and conflicts are checked here, on locked rows, and guarded by a unique index.
     */
    public AssignmentDto dispatch(Connection c, IncidentRecord incident, TeamRecord team, String actor,
                                  int assigningCenterId, boolean mutualAid, TeamRecommendation hint, Outbox outbox)
            throws SQLException, ConflictException {
        if (!incident.status().isActive()) {
            throw new ConflictException("Incident " + incident.code() + " is "
                    + incident.status().label().toLowerCase(Locale.ROOT) + ": no team can be dispatched");
        }
        if (!team.status().isDispatchable()) {
            throw new ConflictException(team.code() + " is " + team.status().label().toLowerCase(Locale.ROOT)
                    + " and cannot be dispatched");
        }
        if (team.link() != LinkStatus.ONLINE) {
            throw new ConflictException(team.code() + " is unreachable (" + team.link().label().toLowerCase(Locale.ROOT)
                    + "): the dispatch order could not be delivered");
        }

        long assignmentId = repos.assignments().insert(c, new NewAssignment(incident.id(), team.id(), actor,
                assigningCenterId, mutualAid,
                hint == null ? null : hint.score(),
                hint == null ? null : hint.rationale(),
                hint == null ? null : hint.distanceKm(),
                hint == null ? null : hint.etaMinutes()));
        repos.teams().updateStatus(c, team.id(), TeamStatus.EN_ROUTE);
        if (incident.status() == IncidentStatus.REPORTED) {
            repos.incidents().updateStatus(c, incident.id(), IncidentStatus.DISPATCHED);
            repos.history().insert(c, incident.id(), "STATUS_CHANGED", IncidentStatus.REPORTED,
                    IncidentStatus.DISPATCHED, "system", "First team dispatched");
        } else {
            repos.incidents().touch(c, incident.id());
        }
        String how = hint == null ? "manual dispatch, no engine advice"
                : String.format(Locale.ROOT, "engine score %.1f/100, ETA %.0f min", hint.score(), hint.etaMinutes());
        repos.history().insert(c, incident.id(), "TEAM_DISPATCHED", null, null, actor,
                team.code() + " dispatched (" + how + ")" + (mutualAid ? ", mutual aid from " + team.centerCode() : ""));

        AssignmentDto assignment = repos.assignments().findById(c, assignmentId).orElseThrow();
        IncidentDto incidentDto = repos.incidents().findById(c, incident.id()).orElseThrow();
        outbox.add(LiveEvent.of(EventType.ASSIGNMENT_CREATED, ORIGIN, incident.centerCode(), EventLevel.INFO,
                team.code() + " dispatched to " + incident.code(), assignment));
        publishTeam(c, team.code(), team.code() + " en route to " + incident.code(), outbox);
        outbox.add(LiveEvent.of(EventType.INCIDENT_UPDATED, ORIGIN, incident.centerCode(), EventLevel.INFO,
                incident.code() + ": " + team.code() + " dispatched", incidentDto));
        outbox.add(new DispatchOrder(DispatchOrder.OrderType.DISPATCH, assignmentId, team.code(), incident.code(),
                incident.title(), incident.category(), incident.severity(), incident.location(),
                instructions(incidentDto), actor, clock.instant()));
        outbox.add(journal.record(c, EventLevel.INFO, "OPERATOR", "TEAM_DISPATCHED",
                team.code() + " dispatched to " + incident.code() + " by " + actor + (mutualAid ? " (mutual aid)" : ""),
                incident.centerCode(), incident.code()));
        return assignment;
    }

    /** Closes an active assignment and orders the team back to base. The incident must be locked by the caller. */
    public void release(Connection c, IncidentRecord incident, AssignmentRecord assignment, AssignmentStatus closing,
                        String actor, String reason, Outbox outbox) throws SQLException {
        TeamRecord team = repos.teams().lockByCode(c, assignment.teamCode()).orElseThrow();
        repos.assignments().close(c, assignment.id(), closing);
        repos.teams().updateStatus(c, team.id(),
                team.status() == TeamStatus.OUT_OF_SERVICE ? TeamStatus.OUT_OF_SERVICE : TeamStatus.RETURNING);
        boolean completed = closing == AssignmentStatus.COMPLETED;
        repos.history().insert(c, incident.id(), completed ? "TEAM_RELEASED" : "TEAM_RECALLED", null, null, actor,
                team.code() + (completed ? " released, returning to base" : " recalled")
                        + (reason == null ? "" : ": " + reason));
        AssignmentDto dto = repos.assignments().findById(c, assignment.id()).orElseThrow();
        outbox.add(LiveEvent.of(EventType.ASSIGNMENT_UPDATED, ORIGIN, incident.centerCode(), EventLevel.INFO,
                team.code() + (completed ? " released from " : " recalled from ") + incident.code(), dto));
        publishTeam(c, team.code(), team.code() + " returning to base", outbox);
        outbox.add(new DispatchOrder(DispatchOrder.OrderType.RECALL, assignment.id(), team.code(), incident.code(),
                incident.title(), incident.category(), incident.severity(), team.base(),
                completed ? "Mission completed, return to base" : "Mission cancelled, return to base",
                actor, clock.instant()));
    }

    /** Field report ARRIVED_ON_SCENE. Returns false for late or duplicate reports (idempotent). */
    public boolean arrived(Connection c, long assignmentId, String teamCode, Outbox outbox) throws SQLException {
        Optional<AssignmentRecord> found = repos.assignments().findRecord(c, assignmentId);
        if (found.isEmpty() || !found.get().teamCode().equals(teamCode)) {
            return false;
        }
        IncidentRecord incident = repos.incidents().lockById(c, found.get().incidentId()).orElseThrow();
        TeamRecord team = repos.teams().lockByCode(c, teamCode).orElseThrow();
        AssignmentRecord assignment = repos.assignments().findRecord(c, assignmentId).orElseThrow();
        if (assignment.status() != AssignmentStatus.DISPATCHED) {
            return false;
        }
        repos.assignments().markOnScene(c, assignment.id());
        repos.teams().updateStatus(c, team.id(), TeamStatus.ON_SCENE);
        if (incident.status() == IncidentStatus.DISPATCHED) {
            repos.incidents().updateStatus(c, incident.id(), IncidentStatus.ON_SCENE);
            repos.history().insert(c, incident.id(), "STATUS_CHANGED", IncidentStatus.DISPATCHED,
                    IncidentStatus.ON_SCENE, "system", "First team on scene");
        } else {
            repos.incidents().touch(c, incident.id());
        }
        repos.history().insert(c, incident.id(), "TEAM_ON_SCENE", null, null, teamCode, teamCode + " arrived on scene");
        outbox.add(LiveEvent.of(EventType.ASSIGNMENT_UPDATED, ORIGIN, incident.centerCode(), EventLevel.INFO,
                teamCode + " on scene at " + incident.code(),
                repos.assignments().findById(c, assignment.id()).orElseThrow()));
        publishTeam(c, teamCode, teamCode + " on scene at " + incident.code(), outbox);
        outbox.add(LiveEvent.of(EventType.INCIDENT_UPDATED, ORIGIN, incident.centerCode(), EventLevel.INFO,
                incident.code() + ": " + teamCode + " on scene",
                repos.incidents().findById(c, incident.id()).orElseThrow()));
        outbox.add(journal.record(c, EventLevel.INFO, "FIELD", "TEAM_ON_SCENE",
                teamCode + " arrived on scene at " + incident.code(), incident.centerCode(), incident.code()));
        return true;
    }

    /** Field report RETURNED_TO_BASE: a returning team becomes available again. */
    public boolean returnedToBase(Connection c, String teamCode, Outbox outbox) throws SQLException {
        Optional<TeamRecord> found = repos.teams().lockByCode(c, teamCode);
        if (found.isEmpty() || found.get().status() != TeamStatus.RETURNING) {
            return false;
        }
        TeamRecord team = found.get();
        repos.teams().updateStatusAndPosition(c, team.id(), TeamStatus.AVAILABLE, team.base());
        publishTeam(c, teamCode, teamCode + " back at base, available", outbox);
        return true;
    }

    void publishTeam(Connection c, String teamCode, String summary, Outbox outbox) throws SQLException {
        repos.teams().findByCode(c, teamCode).ifPresent(t ->
                outbox.add(LiveEvent.of(EventType.TEAM_UPDATED, ORIGIN, t.centerCode(), EventLevel.INFO, summary, t)));
    }

    private static String instructions(IncidentDto incident) {
        StringBuilder text = new StringBuilder("Proceed to ")
                .append(incident.address() == null ? incident.location().toString() : incident.address())
                .append(": ").append(incident.severity().label().toUpperCase(Locale.ROOT)).append(' ')
                .append(incident.category().label().toLowerCase(Locale.ROOT));
        if (incident.estimatedVictims() > 0) {
            text.append(", ").append(incident.estimatedVictims()).append(" victim(s) reported");
        }
        return text.toString();
    }
}
