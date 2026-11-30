package com.resqnet.server.application;

import com.resqnet.common.dto.AgentLinkDto;
import com.resqnet.common.dto.DashboardSnapshot;
import com.resqnet.common.dto.SystemEventDto;
import com.resqnet.common.dto.SystemStatus;
import com.resqnet.common.error.NotFoundException;
import com.resqnet.common.error.ResqnetException;
import com.resqnet.common.messaging.SimulationCommand;
import com.resqnet.common.model.EventLevel;
import com.resqnet.server.application.SessionRegistry.Session;
import com.resqnet.server.monitoring.HealthMonitor;
import com.resqnet.server.monitoring.Metrics;
import com.resqnet.server.persistence.Database;
import com.resqnet.server.persistence.Repositories;
import com.resqnet.server.persistence.StatsRepository.IncidentFigures;
import com.resqnet.server.persistence.StatsRepository.TeamFigures;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

/** Dashboard figures, technical monitoring and the (clearly identified) failure simulation. */
public final class MonitoringManager {

    private final Database db;
    private final Repositories repos;
    private final HealthMonitor health;
    private final LinkMonitor links;
    private final Metrics metrics;
    private final SessionRegistry sessions;
    private final Journal journal;
    private final EventPublisher publisher;
    private final Clock clock;
    private final Instant startedAt;

    public MonitoringManager(Database db, Repositories repos, HealthMonitor health, LinkMonitor links, Metrics metrics,
                             SessionRegistry sessions, Journal journal, EventPublisher publisher, Clock clock,
                             Instant startedAt) {
        this.db = db;
        this.repos = repos;
        this.health = health;
        this.links = links;
        this.metrics = metrics;
        this.sessions = sessions;
        this.journal = journal;
        this.publisher = publisher;
        this.clock = clock;
        this.startedAt = startedAt;
    }

    public DashboardSnapshot dashboard() throws ResqnetException {
        return db.read(c -> {
            IncidentFigures incidents = repos.stats().incidentFigures(c);
            TeamFigures teams = repos.stats().teamFigures(c);
            return new DashboardSnapshot(incidents.total(), incidents.active(), incidents.critical(),
                    incidents.resolvedToday(), teams.total(), teams.available(), teams.engaged(), teams.outOfService(),
                    teams.online(), teams.lost(), repos.stats().activeByCategory(c),
                    repos.stats().activeBySeverity(c), repos.stats().reportedLast24h(c),
                    incidents.avgResponseMinutes(), clock.instant());
        });
    }

    public SystemStatus systemStatus() {
        return new SystemStatus(health.snapshot(), links.stats(), metrics.snapshot(), startedAt,
                sessions.operatorsOnline(), clock.instant());
    }

    public List<SystemEventDto> recentEvents(int limit) throws ResqnetException {
        int bounded = Math.max(1, Math.min(500, limit));
        return db.read(c -> repos.events().recent(c, bounded));
    }

    public List<AgentLinkDto> agentLinks() {
        return links.links();
    }

    public void simulateLinkFailure(Session session, String teamCode, int durationSeconds) throws ResqnetException {
        Validation.teamCode(teamCode);
        requireTeam(teamCode);
        int duration = Math.max(0, Math.min(600, durationSeconds));
        publisher.publishSimulationCommand(new SimulationCommand(SimulationCommand.Action.CUT_LINK, teamCode, duration,
                session.username(), clock.instant()));
        journal.log(EventLevel.WARNING, "SIMULATION", "LINK_CUT_REQUESTED",
                "SIMULATION: radio link of " + teamCode + " cut by " + session.username()
                        + (duration == 0 ? " until restored" : " for " + duration + " s"),
                session.centerCode(), teamCode);
    }

    public void restoreLink(Session session, String teamCode) throws ResqnetException {
        Validation.teamCode(teamCode);
        requireTeam(teamCode);
        publisher.publishSimulationCommand(new SimulationCommand(SimulationCommand.Action.RESTORE_LINK, teamCode, 0,
                session.username(), clock.instant()));
        journal.log(EventLevel.INFO, "SIMULATION", "LINK_RESTORE_REQUESTED",
                "SIMULATION: radio link of " + teamCode + " restored by " + session.username(),
                session.centerCode(), teamCode);
    }

    private void requireTeam(String teamCode) throws ResqnetException {
        if (db.read(c -> repos.teams().findByCode(c, teamCode)).isEmpty()) {
            throw new NotFoundException("Team " + teamCode + " not found");
        }
    }
}
