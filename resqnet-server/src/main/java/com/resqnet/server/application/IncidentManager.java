package com.resqnet.server.application;

import static com.resqnet.server.application.Outbox.ORIGIN;

import com.resqnet.common.dto.IncidentDetails;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.NewIncidentRequest;
import com.resqnet.common.error.AccessDeniedException;
import com.resqnet.common.error.NotFoundException;
import com.resqnet.common.error.ResqnetException;
import com.resqnet.common.error.ValidationException;
import com.resqnet.common.messaging.EventType;
import com.resqnet.common.messaging.LiveEvent;
import com.resqnet.common.model.AssignmentStatus;
import com.resqnet.common.model.EventLevel;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.Severity;
import com.resqnet.server.application.SessionRegistry.Session;
import com.resqnet.server.persistence.Database;
import com.resqnet.server.persistence.Records.AssignmentRecord;
import com.resqnet.server.persistence.Records.IncidentRecord;
import com.resqnet.server.persistence.Repositories;
import java.util.List;
import java.util.Locale;

/** Incident management use cases. */
public final class IncidentManager {

    private final Database db;
    private final Repositories repos;
    private final MissionCoordinator missions;
    private final Journal journal;
    private final EventPublisher publisher;
    private final TriageService triage;

    public IncidentManager(Database db, Repositories repos, MissionCoordinator missions, Journal journal,
                           EventPublisher publisher, TriageService triage) {
        this.db = db;
        this.repos = repos;
        this.missions = missions;
        this.journal = journal;
        this.publisher = publisher;
        this.triage = triage;
    }

    public IncidentDto report(Session session, NewIncidentRequest request) throws ResqnetException {
        Validation.incident(request);
        Outbox outbox = new Outbox();
        IncidentDto created = db.inTransaction(c -> {
            long id = repos.incidents().insert(c, request, session.centerId(), session.username());
            IncidentDto dto = repos.incidents().findById(c, id).orElseThrow();
            repos.history().insert(c, id, "REPORTED", null, IncidentStatus.REPORTED, session.username(),
                    "Emergency reported: " + dto.title());
            EventLevel level = levelOf(dto.severity());
            String summary = dto.severity().label().toUpperCase(Locale.ROOT) + " "
                    + dto.category().label().toLowerCase(Locale.ROOT) + " reported: " + dto.title();
            outbox.add(LiveEvent.of(EventType.INCIDENT_CREATED, ORIGIN, session.centerCode(), level,
                    dto.code() + " " + summary, dto));
            outbox.add(journal.record(c, level, "OPERATOR", "INCIDENT_REPORTED", summary, session.centerCode(),
                    dto.code()));
            return dto;
        });
        outbox.flush(publisher);
        triage.requestRecompute();
        return created;
    }

    public List<IncidentDto> list(boolean activeOnly) throws ResqnetException {
        return db.read(c -> repos.incidents().find(c, activeOnly, 500));
    }

    public IncidentDetails details(String incidentCode) throws ResqnetException {
        Validation.incidentCode(incidentCode);
        return db.read(c -> {
            IncidentDto incident = repos.incidents().findByCode(c, incidentCode)
                    .orElseThrow(() -> new NotFoundException("Incident " + incidentCode + " not found"));
            return new IncidentDetails(incident, repos.assignments().findByIncident(c, incident.id()),
                    repos.history().findByIncident(c, incident.id()));
        });
    }

    /** Explicit status change; resolving or cancelling releases the engaged teams and recalls them. */
    public IncidentDto changeStatus(Session session, String incidentCode, IncidentStatus target, String note)
            throws ResqnetException {
        Validation.incidentCode(incidentCode);
        if (target == null) {
            throw new ValidationException("Target status is required");
        }
        String cleanNote = Validation.optionalText(note, 300, "Note");
        Outbox outbox = new Outbox();
        IncidentDto updated = db.inTransaction(c -> {
            IncidentRecord incident = repos.incidents().lockByCode(c, incidentCode)
                    .orElseThrow(() -> new NotFoundException("Incident " + incidentCode + " not found"));
            requireOwnCenter(session, incident);
            if (!incident.status().canTransitionTo(target)) {
                throw new ValidationException("Cannot change " + incidentCode + " from "
                        + incident.status().label() + " to " + target.label());
            }
            if (target == IncidentStatus.RESOLVED || target == IncidentStatus.CANCELLED) {
                AssignmentStatus closing = target == IncidentStatus.RESOLVED
                        ? AssignmentStatus.COMPLETED : AssignmentStatus.CANCELLED;
                for (AssignmentRecord assignment : repos.assignments().findActiveByIncident(c, incident.id())) {
                    missions.release(c, incident, assignment, closing, session.username(), null, outbox);
                }
                for (long aidId : repos.mutualAid().cancelPendingForIncident(c, incident.id(),
                        "Incident " + target.label().toLowerCase(Locale.ROOT))) {
                    repos.mutualAid().findById(c, aidId).ifPresent(m -> outbox.add(LiveEvent.of(
                            EventType.MUTUAL_AID_UPDATED, ORIGIN, m.targetCenter(), EventLevel.INFO,
                            "Mutual-aid request #" + m.id() + " cancelled", m)));
                }
            }
            repos.incidents().updateStatus(c, incident.id(), target);
            repos.history().insert(c, incident.id(), "STATUS_CHANGED", incident.status(), target,
                    session.username(), cleanNote == null ? "Status changed to " + target.label() : cleanNote);
            IncidentDto dto = repos.incidents().findById(c, incident.id()).orElseThrow();
            outbox.add(LiveEvent.of(EventType.INCIDENT_UPDATED, ORIGIN, incident.centerCode(), EventLevel.INFO,
                    incidentCode + " " + target.label().toLowerCase(Locale.ROOT), dto));
            outbox.add(journal.record(c, EventLevel.INFO, "OPERATOR", "INCIDENT_STATUS",
                    incidentCode + ": " + incident.status().label() + " -> " + target.label() + " by "
                            + session.username(), incident.centerCode(), incidentCode));
            return dto;
        });
        outbox.flush(publisher);
        triage.requestRecompute();
        return updated;
    }

    public IncidentDto addNote(Session session, String incidentCode, String note) throws ResqnetException {
        Validation.incidentCode(incidentCode);
        String text = Validation.requiredText(note, 2, 300, "Note");
        Outbox outbox = new Outbox();
        IncidentDto updated = db.inTransaction(c -> {
            IncidentRecord incident = repos.incidents().lockByCode(c, incidentCode)
                    .orElseThrow(() -> new NotFoundException("Incident " + incidentCode + " not found"));
            repos.history().insert(c, incident.id(), "NOTE", null, null, session.username(), text);
            repos.incidents().touch(c, incident.id());
            IncidentDto dto = repos.incidents().findById(c, incident.id()).orElseThrow();
            outbox.add(LiveEvent.of(EventType.INCIDENT_UPDATED, ORIGIN, incident.centerCode(), EventLevel.INFO,
                    incidentCode + ": note added by " + session.username(), dto));
            return dto;
        });
        outbox.flush(publisher);
        return updated;
    }

    static void requireOwnCenter(Session session, IncidentRecord incident) throws AccessDeniedException {
        if (!incident.centerCode().equals(session.centerCode())) {
            throw new AccessDeniedException("Incident " + incident.code() + " is handled by center "
                    + incident.centerCode() + "; only that center can modify it");
        }
    }

    static EventLevel levelOf(Severity severity) {
        return switch (severity) {
            case CRITICAL -> EventLevel.CRITICAL;
            case HIGH -> EventLevel.WARNING;
            default -> EventLevel.INFO;
        };
    }
}
