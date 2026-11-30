package com.resqnet.server.distributed.rmi;

import com.resqnet.common.dto.AgentLinkDto;
import com.resqnet.common.dto.AllocationAdvice;
import com.resqnet.common.dto.AssignmentDto;
import com.resqnet.common.dto.CenterSnapshot;
import com.resqnet.common.dto.DashboardSnapshot;
import com.resqnet.common.dto.IncidentDetails;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.dto.MutualAidDto;
import com.resqnet.common.dto.NewIncidentRequest;
import com.resqnet.common.dto.NewTeamRequest;
import com.resqnet.common.dto.OperatorSession;
import com.resqnet.common.dto.ServerInfo;
import com.resqnet.common.dto.SystemEventDto;
import com.resqnet.common.dto.SystemStatus;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.error.ResqnetException;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.rmi.AllocationService;
import com.resqnet.common.rmi.AuthService;
import com.resqnet.common.rmi.CoordinationService;
import com.resqnet.common.rmi.IncidentService;
import com.resqnet.common.rmi.MonitoringService;
import com.resqnet.common.rmi.ServiceNames;
import com.resqnet.common.rmi.TeamService;
import com.resqnet.server.application.AllocationManager;
import com.resqnet.server.application.AuthManager;
import com.resqnet.server.application.CoordinationManager;
import com.resqnet.server.application.IncidentManager;
import com.resqnet.server.application.MonitoringManager;
import com.resqnet.server.application.SessionRegistry;
import com.resqnet.server.application.TeamManager;
import com.resqnet.server.monitoring.Metrics;
import java.rmi.Remote;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Remote implementations of the six RMI services. They are thin adapters: authenticate the session,
 * delegate to the application layer, and let {@link RemoteCallGuard} handle metrics, logging and
 * error translation. RMI dispatches concurrent calls on several threads: all state lives in the
 * thread-safe application layer and in the database.
 */
public final class RemoteServices {

    private RemoteServices() {
    }

    public record Managers(AuthManager auth, IncidentManager incidents, TeamManager teams,
                           AllocationManager allocation, CoordinationManager coordination,
                           MonitoringManager monitoring, SessionRegistry sessions, Metrics metrics,
                           String version, Instant startedAt, Consumer<String> onTeamCreated) {
    }

    /** Remote objects keyed by their logical (JNDI) name. */
    public static Map<String, Remote> create(Managers m) {
        RemoteCallGuard guard = new RemoteCallGuard(m.metrics());
        Map<String, Remote> services = new LinkedHashMap<>();
        services.put(ServiceNames.AUTH, new Auth(m, guard));
        services.put(ServiceNames.INCIDENTS, new Incidents(m, guard));
        services.put(ServiceNames.TEAMS, new Teams(m, guard));
        services.put(ServiceNames.ALLOCATION, new Allocation(m, guard));
        services.put(ServiceNames.COORDINATION, new Coordination(m, guard));
        services.put(ServiceNames.MONITORING, new Monitoring(m, guard));
        return services;
    }

    static final class Auth implements AuthService {
        private final Managers m;
        private final RemoteCallGuard guard;

        Auth(Managers m, RemoteCallGuard guard) {
            this.m = m;
            this.guard = guard;
        }

        @Override
        public ServerInfo serverInfo() {
            m.metrics().rmiCalls.increment();
            return new ServerInfo("RESQNET Coordination Server", m.version(), Instant.now(), m.startedAt(),
                    System.getProperty("java.version"));
        }

        @Override
        public OperatorSession login(String username, char[] password) throws ResqnetException {
            return guard.call("AuthService.login", () -> m.auth().login(username, password));
        }

        @Override
        public void logout(String token) {
            m.auth().logout(token);
        }
    }

    static final class Incidents implements IncidentService {
        private final Managers m;
        private final RemoteCallGuard guard;

        Incidents(Managers m, RemoteCallGuard guard) {
            this.m = m;
            this.guard = guard;
        }

        @Override
        public IncidentDto report(String token, NewIncidentRequest request) throws ResqnetException {
            return guard.call("IncidentService.report",
                    () -> m.incidents().report(m.sessions().requireOperator(token), request));
        }

        @Override
        public List<IncidentDto> list(String token, boolean activeOnly) throws ResqnetException {
            return guard.call("IncidentService.list", () -> {
                m.sessions().require(token);
                return m.incidents().list(activeOnly);
            });
        }

        @Override
        public IncidentDetails details(String token, String incidentCode) throws ResqnetException {
            return guard.call("IncidentService.details", () -> {
                m.sessions().require(token);
                return m.incidents().details(incidentCode);
            });
        }

        @Override
        public IncidentDto changeStatus(String token, String incidentCode, IncidentStatus target, String note)
                throws ResqnetException {
            return guard.call("IncidentService.changeStatus",
                    () -> m.incidents().changeStatus(m.sessions().requireOperator(token), incidentCode, target, note));
        }

        @Override
        public IncidentDto addNote(String token, String incidentCode, String note) throws ResqnetException {
            return guard.call("IncidentService.addNote",
                    () -> m.incidents().addNote(m.sessions().requireOperator(token), incidentCode, note));
        }
    }

    static final class Teams implements TeamService {
        private final Managers m;
        private final RemoteCallGuard guard;

        Teams(Managers m, RemoteCallGuard guard) {
            this.m = m;
            this.guard = guard;
        }

        @Override
        public List<TeamDto> list(String token) throws ResqnetException {
            return guard.call("TeamService.list", () -> {
                m.sessions().require(token);
                return m.teams().list();
            });
        }

        @Override
        public TeamDto get(String token, String teamCode) throws ResqnetException {
            return guard.call("TeamService.get", () -> {
                m.sessions().require(token);
                return m.teams().get(teamCode);
            });
        }

        @Override
        public TeamDto create(String token, NewTeamRequest request) throws ResqnetException {
            return guard.call("TeamService.create", () -> {
                TeamDto created = m.teams().create(m.sessions().requireOperator(token), request);
                m.onTeamCreated().accept(created.code());
                return created;
            });
        }

        @Override
        public TeamDto setInService(String token, String teamCode, boolean inService, String reason)
                throws ResqnetException {
            return guard.call("TeamService.setInService",
                    () -> m.teams().setInService(m.sessions().requireOperator(token), teamCode, inService, reason));
        }
    }

    static final class Allocation implements AllocationService {
        private final Managers m;
        private final RemoteCallGuard guard;

        Allocation(Managers m, RemoteCallGuard guard) {
            this.m = m;
            this.guard = guard;
        }

        @Override
        public AllocationAdvice recommend(String token, String incidentCode, int maxResults) throws ResqnetException {
            return guard.call("AllocationService.recommend",
                    () -> m.allocation().recommend(m.sessions().requireOperator(token), incidentCode, maxResults));
        }

        @Override
        public AssignmentDto dispatch(String token, String incidentCode, String teamCode) throws ResqnetException {
            return guard.call("AllocationService.dispatch",
                    () -> m.allocation().dispatch(m.sessions().requireOperator(token), incidentCode, teamCode));
        }

        @Override
        public AssignmentDto cancel(String token, long assignmentId, String reason) throws ResqnetException {
            return guard.call("AllocationService.cancel",
                    () -> m.allocation().cancel(m.sessions().requireOperator(token), assignmentId, reason));
        }

        @Override
        public List<AssignmentDto> activeAssignments(String token) throws ResqnetException {
            return guard.call("AllocationService.activeAssignments", () -> {
                m.sessions().require(token);
                return m.allocation().activeAssignments();
            });
        }

        @Override
        public List<IncidentPriorityDto> priorities(String token) throws ResqnetException {
            return guard.call("AllocationService.priorities", () -> {
                m.sessions().require(token);
                return m.allocation().priorities();
            });
        }
    }

    static final class Coordination implements CoordinationService {
        private final Managers m;
        private final RemoteCallGuard guard;

        Coordination(Managers m, RemoteCallGuard guard) {
            this.m = m;
            this.guard = guard;
        }

        @Override
        public List<CenterSnapshot> centers(String token) throws ResqnetException {
            return guard.call("CoordinationService.centers", () -> {
                m.sessions().require(token);
                return m.coordination().centers();
            });
        }

        @Override
        public MutualAidDto requestMutualAid(String token, String incidentCode, String teamCode, String message)
                throws ResqnetException {
            return guard.call("CoordinationService.requestMutualAid", () ->
                    m.coordination().request(m.sessions().requireOperator(token), incidentCode, teamCode, message));
        }

        @Override
        public MutualAidDto respond(String token, long requestId, boolean accept, String note)
                throws ResqnetException {
            return guard.call("CoordinationService.respond",
                    () -> m.coordination().respond(m.sessions().requireOperator(token), requestId, accept, note));
        }

        @Override
        public List<MutualAidDto> mutualAidRequests(String token, boolean openOnly) throws ResqnetException {
            return guard.call("CoordinationService.mutualAidRequests",
                    () -> m.coordination().requests(m.sessions().requireOperator(token), openOnly));
        }
    }

    static final class Monitoring implements MonitoringService {
        private final Managers m;
        private final RemoteCallGuard guard;

        Monitoring(Managers m, RemoteCallGuard guard) {
            this.m = m;
            this.guard = guard;
        }

        @Override
        public DashboardSnapshot dashboard(String token) throws ResqnetException {
            return guard.call("MonitoringService.dashboard", () -> {
                m.sessions().require(token);
                return m.monitoring().dashboard();
            });
        }

        @Override
        public SystemStatus systemStatus(String token) throws ResqnetException {
            return guard.call("MonitoringService.systemStatus", () -> {
                m.sessions().require(token);
                return m.monitoring().systemStatus();
            });
        }

        @Override
        public List<SystemEventDto> recentEvents(String token, int limit) throws ResqnetException {
            return guard.call("MonitoringService.recentEvents", () -> {
                m.sessions().require(token);
                return m.monitoring().recentEvents(limit);
            });
        }

        @Override
        public List<AgentLinkDto> agentLinks(String token) throws ResqnetException {
            return guard.call("MonitoringService.agentLinks", () -> {
                m.sessions().require(token);
                return m.monitoring().agentLinks();
            });
        }

        @Override
        public void simulateLinkFailure(String token, String teamCode, int durationSeconds) throws ResqnetException {
            guard.run("MonitoringService.simulateLinkFailure", () ->
                    m.monitoring().simulateLinkFailure(m.sessions().requireOperator(token), teamCode, durationSeconds));
        }

        @Override
        public void restoreLink(String token, String teamCode) throws ResqnetException {
            guard.run("MonitoringService.restoreLink",
                    () -> m.monitoring().restoreLink(m.sessions().requireOperator(token), teamCode));
        }
    }
}
