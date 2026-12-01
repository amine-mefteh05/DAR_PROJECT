package com.resqnet.console.service;

import com.resqnet.common.dto.AgentLinkDto;
import com.resqnet.common.dto.AssignmentDto;
import com.resqnet.common.dto.CenterSnapshot;
import com.resqnet.common.dto.DashboardSnapshot;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.dto.MutualAidDto;
import com.resqnet.common.dto.ServiceHealth;
import com.resqnet.common.dto.SystemEventDto;
import com.resqnet.common.dto.SystemStatus;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.messaging.EventType;
import com.resqnet.common.messaging.LiveEvent;
import com.resqnet.common.messaging.PriorityList;
import com.resqnet.common.messaging.ServerPulse;
import com.resqnet.common.messaging.TelemetryUpdate;
import com.resqnet.common.model.EventLevel;
import com.resqnet.common.model.MutualAidStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.ObservableMap;
import javafx.util.Duration;

/**
 * Observable operational picture of the console. Initial state comes from RMI snapshots; it is then
 * kept current by JMS live events (each event carries a full snapshot of the changed entity and a
 * version number, so out-of-order or duplicated events are harmless). A periodic RMI resync acts as a
 * safety net. All collections are mutated on the JavaFX thread only.
 */
public final class ConsoleState {

    public record Notice(Instant at, EventLevel level, String title, String message, String refCode, String target) {
    }

    public final ObservableList<IncidentDto> incidents = FXCollections.observableArrayList();
    public final ObservableList<TeamDto> teams = FXCollections.observableArrayList();
    public final ObservableList<AssignmentDto> assignments = FXCollections.observableArrayList();
    public final ObservableMap<String, IncidentPriorityDto> priorities = FXCollections.observableHashMap();
    public final ObservableList<SystemEventDto> journal = FXCollections.observableArrayList();
    public final ObservableList<CenterSnapshot> centers = FXCollections.observableArrayList();
    public final ObservableList<MutualAidDto> mutualAid = FXCollections.observableArrayList();
    public final ObservableList<AgentLinkDto> links = FXCollections.observableArrayList();
    public final ObservableList<Notice> notices = FXCollections.observableArrayList();
    public final ObjectProperty<DashboardSnapshot> dashboard = new SimpleObjectProperty<>();
    public final ObjectProperty<SystemStatus> system = new SimpleObjectProperty<>();
    public final ObjectProperty<Instant> lastPulse = new SimpleObjectProperty<>();
    public final ObjectProperty<Instant> lastSync = new SimpleObjectProperty<>();
    public final BooleanProperty serverReachable = new SimpleBooleanProperty(true);
    public final BooleanProperty liveFeedUp = new SimpleBooleanProperty(false);
    /** Incremented whenever positions change: the map listens to it to redraw in batches. */
    public final LongProperty positionsVersion = new SimpleLongProperty();
    public final LongProperty eventsReceived = new SimpleLongProperty();

    private final Backend backend;
    private final List<Consumer<Notice>> noticeListeners = new CopyOnWriteArrayList<>();
    private final Map<String, TelemetryUpdate> pendingTelemetry = new ConcurrentHashMap<>();
    private final PauseTransition dashboardDebounce = new PauseTransition(Duration.millis(600));
    private final List<Timeline> timelines = new ArrayList<>();
    /** Snapshot requests issued (FX thread) and entities modified by events since a given request. */
    private long requestEpoch;
    private final Map<String, Long> touched = new java.util.HashMap<>();

    public ConsoleState(Backend backend) {
        this.backend = backend;
        dashboardDebounce.setOnFinished(e -> refreshDashboard());
    }

    public void onNotice(Consumer<Notice> listener) {
        noticeListeners.add(listener);
    }

    // ------------------------------------------------------------------ synchronisation

    /** Starts the periodic refreshes (FX thread). */
    public void startSync() {
        every(Duration.millis(400), this::flushTelemetry);
        every(Duration.seconds(2), () -> {
            Instant pulse = lastPulse.get();
            liveFeedUp.set(pulse != null && pulse.isAfter(Instant.now().minusSeconds(15)));
        });
        every(Duration.seconds(5), this::refreshMonitoring);
        every(Duration.seconds(15), this::refreshDashboard);
        every(Duration.seconds(30), this::loadAll);
    }

    private void every(Duration period, Runnable action) {
        Timeline timeline = new Timeline(new KeyFrame(period, e -> action.run()));
        timeline.setCycleCount(Timeline.INDEFINITE);
        timeline.play();
        timelines.add(timeline);
    }

    public void stopSync() {
        timelines.forEach(Timeline::stop);
        timelines.clear();
    }

    /**
     * Full snapshot through RMI (login, periodic safety resync). The snapshot may be older than JMS events
     * applied while it was in flight, so it is merged, never blindly copied: versions decide for incidents
     * and teams, and entries touched by events after the request are kept as they are.
     */
    public void loadAll() {
        String token = backend.token();
        if (token == null) {
            return;
        }
        long epoch = beginSnapshot();
        Async.call(() -> new Snapshot(
                backend.incidents().list(token, false),
                backend.teams().list(token),
                backend.allocation().activeAssignments(token),
                backend.allocation().priorities(token),
                backend.coordination().mutualAidRequests(token, false),
                backend.monitoring().recentEvents(token, 120)))
                .whenComplete((s, error) -> Platform.runLater(() -> {
                    serverReachable.set(error == null || !Async.isConnectivityProblem(error));
                    if (error == null) {
                        merge(s, epoch);
                    }
                }));
        refreshDashboard();
        refreshMonitoring();
    }

    /** Opens a snapshot request: entities changed by events from now on win over that snapshot (FX thread). */
    long beginSnapshot() {
        return ++requestEpoch;
    }

    /** Merges a snapshot requested at {@code epoch} (FX thread; package-private for tests). */
    void merge(Snapshot s, long epoch) {
        s.incidents().forEach(i -> upsertIfNewer(incidents, i, IncidentDto::code, IncidentDto::version));
        s.teams().forEach(t -> upsertIfNewer(teams, t, TeamDto::code, TeamDto::version));

        Map<Long, AssignmentDto> active = new java.util.HashMap<>();
        s.assignments().forEach(a -> active.put(a.id(), a));
        assignments.removeIf(a -> !active.containsKey(a.id()) && !touchedSince("A" + a.id(), epoch));
        for (AssignmentDto a : s.assignments()) {
            if (!touchedSince("A" + a.id(), epoch)) {
                assignments.removeIf(x -> x.id() == a.id());
                assignments.add(a);
            }
        }

        Instant current = priorities.values().stream().map(IncidentPriorityDto::computedAt)
                .filter(java.util.Objects::nonNull).max(Instant::compareTo).orElse(Instant.EPOCH);
        Instant fetched = s.priorities().stream().map(IncidentPriorityDto::computedAt)
                .filter(java.util.Objects::nonNull).max(Instant::compareTo).orElse(Instant.EPOCH);
        if (!fetched.isBefore(current)) {
            priorities.clear();
            s.priorities().forEach(p -> priorities.put(p.incidentCode(), p));
        }

        for (MutualAidDto m : s.mutualAid()) {
            boolean stale = mutualAid.stream().anyMatch(x -> x.id() == m.id()
                    && x.status() != MutualAidStatus.PENDING && m.status() == MutualAidStatus.PENDING);
            if (!stale) {
                mutualAid.removeIf(x -> x.id() == m.id());
                mutualAid.add(m);
            }
        }
        mutualAid.sort(java.util.Comparator.comparing(MutualAidDto::createdAt).reversed());

        Map<Long, SystemEventDto> entries = new java.util.HashMap<>();
        journal.forEach(e -> entries.put(e.id(), e));
        s.events().forEach(e -> entries.put(e.id(), e));
        journal.setAll(entries.values().stream()
                .sorted(java.util.Comparator.comparingLong(SystemEventDto::id).reversed()).limit(200).toList());

        lastSync.set(Instant.now());
        positionsVersion.set(positionsVersion.get() + 1);
    }

    private boolean touchedSince(String key, long epoch) {
        Long touchedAt = touched.get(key);
        return touchedAt != null && touchedAt >= epoch;
    }

    record Snapshot(List<IncidentDto> incidents, List<TeamDto> teams, List<AssignmentDto> assignments,
                            List<IncidentPriorityDto> priorities, List<MutualAidDto> mutualAid,
                            List<SystemEventDto> events) {
    }

    public void refreshDashboard() {
        String token = backend.token();
        if (token == null) {
            return;
        }
        Async.call(() -> backend.monitoring().dashboard(token)).whenComplete((d, error) -> Platform.runLater(() -> {
            serverReachable.set(error == null || !Async.isConnectivityProblem(error));
            if (d != null) {
                dashboard.set(d);
            }
        }));
    }

    public void refreshMonitoring() {
        String token = backend.token();
        if (token == null) {
            return;
        }
        Async.call(() -> new Monitoring(backend.monitoring().systemStatus(token), backend.monitoring().agentLinks(token),
                        backend.coordination().centers(token)))
                .whenComplete((m, error) -> Platform.runLater(() -> {
                    serverReachable.set(error == null || !Async.isConnectivityProblem(error));
                    if (m != null) {
                        system.set(m.status());
                        links.setAll(m.links());
                        centers.setAll(m.centers());
                    }
                }));
    }

    private record Monitoring(SystemStatus status, List<AgentLinkDto> links, List<CenterSnapshot> centers) {
    }

    // ------------------------------------------------------------------ live events (JMS)

    /** Entry point of the JMS delivery threads. */
    public void onLiveEvent(LiveEvent event) {
        if (event.type() == EventType.TEAM_TELEMETRY) {
            TelemetryUpdate update = event.payloadAs(TelemetryUpdate.class);
            pendingTelemetry.put(update.teamCode(), update); // coalesced, applied in batches
            return;
        }
        Platform.runLater(() -> apply(event));
    }

    private void apply(LiveEvent event) {
        eventsReceived.set(eventsReceived.get() + 1);
        switch (event.type()) {
            case INCIDENT_CREATED, INCIDENT_UPDATED -> {
                upsert(incidents, event.payloadAs(IncidentDto.class), IncidentDto::code, IncidentDto::version);
                dashboardDebounce.playFromStart();
            }
            case TEAM_CREATED, TEAM_UPDATED -> {
                upsert(teams, event.payloadAs(TeamDto.class), TeamDto::code, TeamDto::version);
                positionsVersion.set(positionsVersion.get() + 1);
                dashboardDebounce.playFromStart();
            }
            case ASSIGNMENT_CREATED, ASSIGNMENT_UPDATED -> {
                AssignmentDto a = event.payloadAs(AssignmentDto.class);
                touched.put("A" + a.id(), requestEpoch);
                assignments.removeIf(x -> x.id() == a.id());
                if (a.status().isActive()) {
                    assignments.add(0, a);
                }
                positionsVersion.set(positionsVersion.get() + 1);
            }
            case PRIORITIES_UPDATED -> {
                priorities.clear();
                event.payloadAs(PriorityList.class).items().forEach(p -> priorities.put(p.incidentCode(), p));
            }
            case ALERT -> {
                SystemEventDto entry = event.payloadAs(SystemEventDto.class);
                journal.add(0, entry);
                if (journal.size() > 200) {
                    journal.remove(200, journal.size());
                }
                // Mutual-aid traffic has its own targeted notifications (coordination topic): no duplicate toast.
                if (entry.level() != EventLevel.INFO && !entry.type().startsWith("MUTUAL_AID")) {
                    notice(new Notice(entry.at(), entry.level(), titleFor(entry), entry.message(), entry.refCode(),
                            entry.refCode() != null && entry.refCode().startsWith("INC") ? "incidents" : "monitoring"));
                }
            }
            case MUTUAL_AID_REQUESTED, MUTUAL_AID_UPDATED -> {
                MutualAidDto aid = event.payloadAs(MutualAidDto.class);
                upsert(mutualAid, aid, m -> String.valueOf(m.id()), m -> 0L);
                String me = backend.centerCode();
                if (event.type() == EventType.MUTUAL_AID_REQUESTED && aid.targetCenter().equals(me)) {
                    notice(new Notice(Instant.now(), EventLevel.WARNING, "Mutual-aid request from " + aid.requestingCenter(),
                            aid.requestingCenter() + " requests " + aid.teamCode() + " for " + aid.incidentCode(),
                            aid.incidentCode(), "centers"));
                } else if (aid.requestingCenter().equals(me) && aid.status() != MutualAidStatus.PENDING) {
                    notice(new Notice(Instant.now(), aid.status() == MutualAidStatus.ACCEPTED ? EventLevel.INFO : EventLevel.WARNING,
                            "Mutual aid " + aid.status().name().toLowerCase(), aid.targetCenter() + " "
                            + aid.status().name().toLowerCase() + " to lend " + aid.teamCode(), aid.incidentCode(), "centers"));
                }
            }
            case SERVICE_HEALTH -> {
                ServiceHealth health = event.payloadAs(ServiceHealth.class);
                SystemStatus current = system.get();
                if (current != null) {
                    List<ServiceHealth> services = new ArrayList<>(current.services());
                    services.replaceAll(s -> s.id().equals(health.id()) ? health : s);
                    system.set(new SystemStatus(services, current.telemetry(), current.counters(),
                            current.serverStartedAt(), current.operatorsOnline(), Instant.now()));
                }
            }
            case SERVER_PULSE -> {
                lastPulse.set(event.payloadAs(ServerPulse.class).at());
                liveFeedUp.set(true);
                serverReachable.set(true);
            }
            case TEAM_TELEMETRY -> {
                // handled in batches by flushTelemetry()
            }
        }
    }

    private void flushTelemetry() {
        if (pendingTelemetry.isEmpty()) {
            return;
        }
        List<TelemetryUpdate> batch = new ArrayList<>(pendingTelemetry.values());
        pendingTelemetry.clear();
        for (TelemetryUpdate update : batch) {
            for (int i = 0; i < teams.size(); i++) {
                TeamDto team = teams.get(i);
                if (team.code().equals(update.teamCode())) {
                    teams.set(i, team.withPosition(update.position(), update.at()));
                    break;
                }
            }
        }
        positionsVersion.set(positionsVersion.get() + 1);
    }

    private void notice(Notice notice) {
        notices.add(0, notice);
        if (notices.size() > 100) {
            notices.remove(100, notices.size());
        }
        noticeListeners.forEach(l -> l.accept(notice));
    }

    private static String titleFor(SystemEventDto e) {
        return switch (e.type()) {
            case "INCIDENT_REPORTED" -> e.level() == EventLevel.CRITICAL ? "Critical incident reported" : "New incident reported";
            case "LINK_LOST" -> "Signal lost";
            case "ASSIGNMENT_CANCELLED" -> "Team recalled";
            default -> e.type().startsWith("SERVICE_") ? "Service status changed"
                    : e.type().startsWith("LINK_CUT") ? "Simulation" : "Operational alert";
        };
    }

    /** Snapshot merge: replaces only with a strictly newer version (equal versions keep the live position data). */
    private static <T> void upsertIfNewer(ObservableList<T> list, T value, Function<T, String> key,
                                          Function<T, Long> version) {
        String k = key.apply(value);
        for (int i = 0; i < list.size(); i++) {
            if (key.apply(list.get(i)).equals(k)) {
                if (version.apply(list.get(i)) < version.apply(value)) {
                    list.set(i, value);
                }
                return;
            }
        }
        list.add(value);
    }

    private static <T> void upsert(ObservableList<T> list, T value, Function<T, String> key, Function<T, Long> version) {
        String k = key.apply(value);
        for (int i = 0; i < list.size(); i++) {
            if (key.apply(list.get(i)).equals(k)) {
                if (version.apply(list.get(i)) <= version.apply(value)) {
                    list.set(i, value);
                }
                return;
            }
        }
        list.add(0, value);
    }

    // ------------------------------------------------------------------ lookups

    public Optional<IncidentDto> incident(String code) {
        return incidents.stream().filter(i -> i.code().equals(code)).findFirst();
    }

    public Optional<TeamDto> team(String code) {
        return teams.stream().filter(t -> t.code().equals(code)).findFirst();
    }

    public Optional<AgentLinkDto> link(String code) {
        return links.stream().filter(l -> l.teamCode().equals(code)).findFirst();
    }

    public long pendingAidForMe() {
        String me = backend.centerCode();
        return mutualAid.stream().filter(m -> m.status() == MutualAidStatus.PENDING && m.targetCenter().equals(me)).count();
    }

    public java.time.Duration sincePulse() {
        Instant pulse = lastPulse.get();
        return pulse == null ? null : java.time.Duration.between(pulse, Instant.now());
    }
}
