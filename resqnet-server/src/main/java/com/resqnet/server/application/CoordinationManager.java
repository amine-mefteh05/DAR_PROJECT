package com.resqnet.server.application;

import static com.resqnet.server.application.Outbox.ORIGIN;

import com.resqnet.common.dto.CenterDto;
import com.resqnet.common.dto.CenterSnapshot;
import com.resqnet.common.dto.MutualAidDto;
import com.resqnet.common.error.AccessDeniedException;
import com.resqnet.common.error.ConflictException;
import com.resqnet.common.error.NotFoundException;
import com.resqnet.common.error.ResqnetException;
import com.resqnet.common.messaging.EventType;
import com.resqnet.common.messaging.LiveEvent;
import com.resqnet.common.model.EventLevel;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.MutualAidStatus;
import com.resqnet.server.application.SessionRegistry.Session;
import com.resqnet.server.persistence.Database;
import com.resqnet.server.persistence.Records.IncidentRecord;
import com.resqnet.server.persistence.Records.MutualAidRecord;
import com.resqnet.server.persistence.Records.TeamRecord;
import com.resqnet.server.persistence.Repositories;
import com.resqnet.server.persistence.StatsRepository.CenterFigures;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Multi-center coordination. A center can borrow a team from another center through a mutual-aid
 * request; the request travels on the coordination topic with a "targetCenter" property, so only the
 * consoles of the target center are notified (JMS message selector).
 */
public final class CoordinationManager {

    private final Database db;
    private final Repositories repos;
    private final MissionCoordinator missions;
    private final SessionRegistry sessions;
    private final Journal journal;
    private final EventPublisher publisher;
    private final TriageService triage;

    public CoordinationManager(Database db, Repositories repos, MissionCoordinator missions, SessionRegistry sessions,
                               Journal journal, EventPublisher publisher, TriageService triage) {
        this.db = db;
        this.repos = repos;
        this.missions = missions;
        this.sessions = sessions;
        this.journal = journal;
        this.publisher = publisher;
        this.triage = triage;
    }

    public List<CenterSnapshot> centers() throws ResqnetException {
        Map<String, Integer> online = sessions.operatorsOnlineByCenter();
        return db.read(c -> {
            Map<String, CenterFigures> figures = repos.stats().centerFigures(c);
            List<CenterSnapshot> result = new ArrayList<>();
            for (CenterDto center : repos.centers().findAll(c)) {
                CenterFigures f = figures.get(center.code());
                result.add(new CenterSnapshot(center, f.activeIncidents(), f.criticalIncidents(), f.teamsTotal(),
                        f.teamsAvailable(), f.teamsEngaged(), f.teamsOffline(), online.getOrDefault(center.code(), 0),
                        f.aidPendingIn(), f.aidPendingOut()));
            }
            return result;
        });
    }

    public MutualAidDto request(Session session, String incidentCode, String teamCode, String message)
            throws ResqnetException {
        Validation.incidentCode(incidentCode);
        Validation.teamCode(teamCode);
        String cleanMessage = Validation.optionalText(message, 300, "Message");
        Outbox outbox = new Outbox();
        MutualAidDto created = db.inTransaction(c -> {
            IncidentRecord incident = repos.incidents().lockByCode(c, incidentCode)
                    .orElseThrow(() -> new NotFoundException("Incident " + incidentCode + " not found"));
            IncidentManager.requireOwnCenter(session, incident);
            if (!incident.status().isActive()) {
                throw new ConflictException(incidentCode + " is no longer active");
            }
            TeamRecord team = repos.teams().lockByCode(c, teamCode)
                    .orElseThrow(() -> new NotFoundException("Team " + teamCode + " not found"));
            if (team.centerCode().equals(session.centerCode())) {
                throw new ConflictException(teamCode + " belongs to your own center: dispatch it directly");
            }
            if (!team.status().isDispatchable() || team.link() != LinkStatus.ONLINE) {
                throw new ConflictException(teamCode + " is not available for mutual aid ("
                        + team.status().label().toLowerCase(Locale.ROOT) + ", " + team.link().label().toLowerCase(Locale.ROOT) + ")");
            }
            int targetCenterId = repos.centers().findByCode(c, team.centerCode()).orElseThrow().id();
            long id = repos.mutualAid().insert(c, incident.id(), team.id(), session.centerId(), targetCenterId,
                    session.username(), cleanMessage);
            repos.history().insert(c, incident.id(), "MUTUAL_AID_REQUESTED", null, null, session.username(),
                    "Mutual aid requested from " + team.centerCode() + " for " + teamCode);
            MutualAidDto dto = repos.mutualAid().findById(c, id).orElseThrow();
            outbox.add(LiveEvent.of(EventType.MUTUAL_AID_REQUESTED, ORIGIN, team.centerCode(), EventLevel.WARNING,
                    session.centerCode() + " requests " + teamCode + " for " + incidentCode, dto));
            outbox.add(journal.record(c, EventLevel.WARNING, "OPERATOR", "MUTUAL_AID_REQUESTED",
                    session.centerCode() + " requested " + teamCode + " from " + team.centerCode() + " for "
                            + incidentCode, session.centerCode(), incidentCode));
            return dto;
        });
        outbox.flush(publisher);
        return created;
    }

    /** Accepting dispatches the borrowed team at once, with the same validations as a local dispatch. */
    public MutualAidDto respond(Session session, long requestId, boolean accept, String note) throws ResqnetException {
        String cleanNote = Validation.optionalText(note, 300, "Note");
        Outbox outbox = new Outbox();
        MutualAidDto result = db.inTransaction(c -> {
            MutualAidDto before = repos.mutualAid().findById(c, requestId)
                    .orElseThrow(() -> new NotFoundException("Mutual-aid request #" + requestId + " not found"));
            // Global lock order: incident, then request, then team (same order as incident closure).
            IncidentRecord incident = repos.incidents().lockByCode(c, before.incidentCode()).orElseThrow();
            MutualAidRecord request = repos.mutualAid().lockById(c, requestId).orElseThrow();
            if (request.targetCenterId() != session.centerId()) {
                throw new AccessDeniedException("Only the center owning the team can answer this request");
            }
            if (request.status() != MutualAidStatus.PENDING) {
                throw new ConflictException("Request #" + requestId + " is already "
                        + request.status().name().toLowerCase(Locale.ROOT));
            }
            Long assignmentId = null;
            if (accept) {
                TeamRecord team = repos.teams().lockByCode(c, before.teamCode()).orElseThrow();
                assignmentId = missions.dispatch(c, incident, team, session.username(), request.requestingCenterId(),
                        true, null, outbox).id();
            }
            repos.mutualAid().respond(c, requestId, accept ? MutualAidStatus.ACCEPTED : MutualAidStatus.DECLINED,
                    session.username(), cleanNote, assignmentId);
            MutualAidDto dto = repos.mutualAid().findById(c, requestId).orElseThrow();
            String text = session.centerCode() + (accept ? " accepted" : " declined") + " to lend " + dto.teamCode()
                    + " for " + dto.incidentCode();
            outbox.add(LiveEvent.of(EventType.MUTUAL_AID_UPDATED, ORIGIN, dto.requestingCenter(),
                    accept ? EventLevel.INFO : EventLevel.WARNING, text, dto));
            outbox.add(journal.record(c, EventLevel.INFO, "OPERATOR", accept ? "MUTUAL_AID_ACCEPTED" : "MUTUAL_AID_DECLINED",
                    text, dto.requestingCenter(), dto.incidentCode()));
            return dto;
        });
        outbox.flush(publisher);
        if (accept) {
            triage.requestRecompute();
        }
        return result;
    }

    public List<MutualAidDto> requests(Session session, boolean openOnly) throws ResqnetException {
        return db.read(c -> repos.mutualAid().findForCenter(c, session.centerId(), openOnly));
    }
}
