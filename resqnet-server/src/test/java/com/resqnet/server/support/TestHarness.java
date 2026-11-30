package com.resqnet.server.support;

import com.resqnet.common.dto.NewIncidentRequest;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.Severity;
import com.resqnet.server.application.AdviceCache;
import com.resqnet.server.application.AllocationManager;
import com.resqnet.server.application.AuthManager;
import com.resqnet.server.application.CoordinationManager;
import com.resqnet.server.application.IncidentManager;
import com.resqnet.server.application.Journal;
import com.resqnet.server.application.MissionCoordinator;
import com.resqnet.server.application.SessionRegistry;
import com.resqnet.server.application.SessionRegistry.Session;
import com.resqnet.server.application.TeamManager;
import com.resqnet.server.application.TriageService;
import com.resqnet.server.persistence.Database;
import com.resqnet.server.persistence.Repositories;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/** The real application layer wired on a fresh database, with recorded messaging and a fake engine. */
public final class TestHarness implements AutoCloseable {

    public static final String PASSWORD = "resqnet2026";

    public final Database db;
    public final Repositories repos = Repositories.create();
    public final RecordingPublisher publisher = new RecordingPublisher();
    public final FakeDecisionAdvisor engine = new FakeDecisionAdvisor();
    public final Clock clock = Clock.systemUTC();
    public final SessionRegistry sessions = new SessionRegistry(Duration.ofHours(1), clock);
    public final Journal journal;
    public final TriageService triage;
    public final MissionCoordinator missions;
    public final IncidentManager incidents;
    public final TeamManager teams;
    public final AllocationManager allocation;
    public final CoordinationManager coordination;
    public final AuthManager auth;

    public TestHarness() throws Exception {
        db = TestDatabase.reset();
        journal = new Journal(db, repos.events(), publisher);
        triage = new TriageService(db, repos, engine, publisher);
        missions = new MissionCoordinator(repos, journal, clock);
        teams = new TeamManager(db, repos, missions, journal, publisher, triage);
        incidents = new IncidentManager(db, repos, missions, journal, publisher, triage);
        allocation = new AllocationManager(db, repos, missions, engine, new AdviceCache(clock), journal, publisher, triage);
        coordination = new CoordinationManager(db, repos, missions, sessions, journal, publisher, triage);
        auth = new AuthManager(db, repos, sessions, journal, clock);
    }

    public Session login(String username) throws Exception {
        return sessions.require(auth.login(username, PASSWORD.toCharArray()).token());
    }

    /** Simulates the first heartbeat of the given units (only reachable units can be dispatched). */
    public void setOnline(String... teamCodes) throws Exception {
        db.inTransaction(c -> {
            for (String code : teamCodes) {
                repos.teams().updateLink(c, code, LinkStatus.ONLINE, Instant.now());
            }
            return null;
        });
    }

    public static NewIncidentRequest fireInBardo() {
        return new NewIncidentRequest("Apartment fire, residents trapped", IncidentCategory.FIRE, Severity.CRITICAL,
                "Thick smoke on the third floor", "Rue de Tunis, Le Bardo", new GeoPoint(36.8092, 10.1340), 6);
    }

    @Override
    public void close() {
        triage.close();
        teams.close();
    }
}
