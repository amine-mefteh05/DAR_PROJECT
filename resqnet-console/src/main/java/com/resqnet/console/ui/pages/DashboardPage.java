package com.resqnet.console.ui.pages;

import com.resqnet.common.dto.DashboardSnapshot;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.dto.ServiceHealth;
import com.resqnet.common.dto.SystemEventDto;
import com.resqnet.common.dto.SystemStatus;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.Severity;
import com.resqnet.console.service.ConsoleState;
import com.resqnet.console.ui.AppContext;
import com.resqnet.console.ui.Icons;
import com.resqnet.console.ui.Page;
import com.resqnet.console.ui.Ui;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import javafx.collections.ListChangeListener;
import javafx.collections.MapChangeListener;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignA;
import org.kordamp.ikonli.materialdesign2.MaterialDesignB;
import org.kordamp.ikonli.materialdesign2.MaterialDesignC;
import org.kordamp.ikonli.materialdesign2.MaterialDesignF;
import org.kordamp.ikonli.materialdesign2.MaterialDesignR;
import org.kordamp.ikonli.materialdesign2.MaterialDesignT;
import org.kordamp.ikonli.materialdesign2.MaterialDesignV;

/** Overview dashboard: operational KPIs, triage queue, live activity and service status. */
public final class DashboardPage extends Page {

    private final HBox kpis = new HBox(14);
    private final VBox queue = new VBox(2);
    private final VBox activity = new VBox(0);
    private final VBox categories = new VBox(10);
    private final VBox severity = new VBox(12);
    private final VBox timeline = new VBox(8);
    private final VBox services = new VBox(10);

    public DashboardPage(AppContext ctx) {
        super(ctx);
    }

    @Override
    public String id() {
        return "overview";
    }

    @Override
    public String title() {
        return "Overview";
    }

    @Override
    public String subtitle() {
        return "Operational picture of Greater Tunis, updated live over JMS";
    }

    @Override
    public Ikon icon() {
        return MaterialDesignV.VIEW_DASHBOARD_OUTLINE;
    }

    @Override
    protected Node build() {
        ConsoleState state = ctx.state();

        VBox queueCard = Ui.card("Priority queue", "Triage computed by the Python decision engine (CORBA)",
                Ui.badge("CORBA", "violet"), queue);
        VBox activityCard = Ui.card("Live activity", "Operational journal, pushed by JMS", Ui.badge("JMS", "info"),
                activity);
        HBox.setHgrow(queueCard, Priority.ALWAYS);
        activityCard.setPrefWidth(400);
        activityCard.setMinWidth(340);
        HBox middle = new HBox(16, queueCard, activityCard);

        VBox categoryCard = Ui.card("Active incidents by category", null, null, categories);
        VBox severityCard = Ui.card("Severity mix", "Active incidents", null, severity);
        VBox timelineCard = Ui.card("Reports, last 24 hours", "Incidents reported per hour", null, timeline);
        VBox servicesCard = Ui.card("Distributed services", "Probed every 5 s by the server", null, services);
        for (VBox card : List.of(categoryCard, severityCard, timelineCard, servicesCard)) {
            HBox.setHgrow(card, Priority.ALWAYS);
            card.setMinWidth(230);
            card.setPrefWidth(300);
        }
        HBox bottom = new HBox(16, categoryCard, severityCard, timelineCard, servicesCard);

        VBox page = new VBox(18, kpis, middle, bottom);
        page.getStyleClass().add("page");

        state.dashboard.addListener((o, a, b) -> {
            renderKpis();
            renderCharts();
        });
        state.priorities.addListener((MapChangeListener<String, IncidentPriorityDto>) c -> renderQueue());
        state.incidents.addListener((ListChangeListener<IncidentDto>) c -> renderQueue());
        state.journal.addListener((ListChangeListener<SystemEventDto>) c -> renderActivity());
        state.system.addListener((o, a, b) -> renderServices());
        state.teams.addListener((ListChangeListener<com.resqnet.common.dto.TeamDto>) c -> renderKpis());

        renderKpis();
        renderQueue();
        renderActivity();
        renderCharts();
        renderServices();

        ScrollPane scroll = new ScrollPane(page);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("page-scroll");
        return scroll;
    }

    @Override
    public void onShow(Object argument) {
        ctx.state().refreshDashboard();
    }

    // ------------------------------------------------------------------ KPIs

    private void renderKpis() {
        DashboardSnapshot d = ctx.state().dashboard.get();
        kpis.getChildren().setAll(
                kpi(MaterialDesignA.ALERT_OUTLINE, "high", "Active emergencies",
                        d == null ? "-" : String.valueOf(d.incidentsActive()), null,
                        d == null ? "" : d.incidentsResolvedToday() + " resolved today · " + d.incidentsTotal() + " on record"),
                kpi(MaterialDesignA.ALERT_OCTAGON_OUTLINE, "critical", "Critical incidents",
                        d == null ? "-" : String.valueOf(d.incidentsCritical()), null, "Severity 4, still active"),
                kpi(MaterialDesignC.CHECK_DECAGRAM_OUTLINE, "success", "Available teams",
                        d == null ? "-" : String.valueOf(d.teamsAvailable()), d == null ? null : "/ " + d.teamsTotal(),
                        d == null ? "" : d.teamsOutOfService() + " out of service"),
                kpi(MaterialDesignF.FIRE_TRUCK, "info", "Teams engaged",
                        d == null ? "-" : String.valueOf(d.teamsEngaged()), null, "En route or on scene"),
                kpi(MaterialDesignR.RADIO_TOWER, "violet", "Field units online",
                        d == null ? "-" : String.valueOf(d.unitsOnline()), d == null ? null : "/ " + d.teamsTotal(),
                        d == null ? "" : d.unitsLost() == 0 ? "All radio links healthy (UDP)" : d.unitsLost() + " radio link(s) lost"),
                kpi(MaterialDesignT.TIMER_OUTLINE, "warning", "Avg. response",
                        d == null || d.avgResponseMinutes() == null ? "-" : Ui.number(d.avgResponseMinutes(), 1), "min",
                        "Dispatch to arrival, 24 h"));
    }

    private static VBox kpi(Ikon ikon, String tone, String label, String value, String unit, String hint) {
        Label v = Ui.label(value, "kpi-value");
        HBox values = Ui.row(6, v);
        values.setAlignment(Pos.BASELINE_LEFT);
        if (unit != null) {
            values.getChildren().add(Ui.label(unit, "kpi-unit"));
        }
        VBox box = new VBox(10, Ui.row(10, Ui.toneIcon(ikon, tone, 19, "kpi-icon"), Ui.label(label, "kpi-label")),
                values, Ui.label(hint, "kpi-hint"));
        box.getStyleClass().add("kpi");
        HBox.setHgrow(box, Priority.ALWAYS);
        box.setMaxWidth(Double.MAX_VALUE);
        return box;
    }

    // ------------------------------------------------------------------ triage queue

    private void renderQueue() {
        ConsoleState state = ctx.state();
        List<IncidentDto> active = state.incidents.stream().filter(IncidentDto::isActive)
                .sorted(Comparator.comparing((IncidentDto i) -> {
                    IncidentPriorityDto p = state.priorities.get(i.code());
                    return p == null ? 999 : p.rank();
                }).thenComparing(i -> -i.severity().level()))
                .limit(7).toList();
        queue.getChildren().clear();
        if (active.isEmpty()) {
            queue.getChildren().add(Ui.emptyState(MaterialDesignC.CHECK_CIRCLE_OUTLINE, "No active emergency",
                    "New reports appear here, ranked by the decision engine."));
            return;
        }
        for (IncidentDto incident : active) {
            IncidentPriorityDto p = state.priorities.get(incident.code());
            Label rank = Ui.label(p == null ? "-" : "#" + p.rank(), "rank-badge");
            if (p != null && p.rank() == 1) {
                rank.getStyleClass().add("first");
            }
            Region severityBar = new Region();
            severityBar.setMinSize(4, 34);
            severityBar.setMaxSize(4, 34);
            severityBar.setStyle("-fx-background-color: " + Ui.severityColor(incident.severity()) + "; -fx-background-radius: 2;");
            VBox text = Ui.col(3,
                    Ui.row(8, Ui.fixed(Ui.label(incident.code(), "code-text")), Ui.severityBadge(incident.severity()),
                            Ui.incidentStatusBadge(incident.status())),
                    Ui.label(incident.title() + "  ·  " + (incident.address() == null ? "" : incident.address()),
                            "text-secondary", "text-small"));
            Node teams = incident.engagedTeams().isEmpty() ? Ui.badge("No team engaged", "critical")
                    : Ui.label(String.join(", ", incident.engagedTeams()), "text-secondary", "text-small", "mono");
            VBox meta = Ui.col(4, teams, Ui.label("Waiting " + Ui.elapsed(incident.reportedAt()) + " · "
                    + incident.centerCode(), "text-muted", "text-small"));
            meta.setMinWidth(170);
            VBox score = Ui.col(4, Ui.label(p == null ? "pending" : Ui.number(p.score(), 0) + " / 100", "text-small", "text-secondary"),
                    Ui.bar(p == null ? 0 : p.score() / 100.0, p != null && p.score() > 70 ? "critical" : "accent"));
            score.setPrefWidth(110);
            score.setMinWidth(110);
            Button allocate = Ui.button("Allocate", MaterialDesignA.ARROW_RIGHT, "btn-ghost");
            allocate.getStyleClass().add("btn-small");
            allocate.setOnAction(e -> ctx.shell().navigate("allocation", incident.code()));
            HBox row = Ui.row(12, rank, severityBar, Ui.toneIcon(Icons.category(incident.category()),
                    Ui.severityTone(incident.severity()).equals("moderate") ? "warning" : Ui.severityTone(incident.severity()),
                    17, "feed-icon"), Ui.grow(text), meta, score, allocate);
            row.getStyleClass().add("list-row");
            if (p != null) {
                Ui.tip(row, p.rationale());
            }
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2) {
                    ctx.shell().navigate("incidents", incident.code());
                }
            });
            queue.getChildren().add(row);
        }
    }

    // ------------------------------------------------------------------ activity feed

    private void renderActivity() {
        activity.getChildren().clear();
        List<SystemEventDto> entries = ctx.state().journal.stream().limit(9).toList();
        if (entries.isEmpty()) {
            activity.getChildren().add(Ui.emptyState(MaterialDesignB.BELL_SLEEP_OUTLINE, "Quiet for now",
                    "Every operational event will be listed here as it happens."));
            return;
        }
        for (SystemEventDto e : entries) {
            Label text = Ui.label(e.message(), "feed-text");
            text.setMaxWidth(290);
            HBox item = Ui.row(10, Ui.toneIcon(Icons.level(e.level()), Ui.levelTone(e.level()), 15, "feed-icon"),
                    Ui.grow(Ui.col(3, text, Ui.label(Ui.time(e.at()) + "  ·  " + e.source(), "feed-meta"))));
            item.setAlignment(Pos.TOP_LEFT);
            item.getStyleClass().add("feed-item");
            activity.getChildren().add(item);
        }
    }

    // ------------------------------------------------------------------ charts

    private void renderCharts() {
        DashboardSnapshot d = ctx.state().dashboard.get();
        categories.getChildren().clear();
        severity.getChildren().clear();
        timeline.getChildren().clear();
        if (d == null) {
            return;
        }
        Map<IncidentCategory, Integer> byCategory = d.activeByCategory();
        int max = byCategory.values().stream().mapToInt(Integer::intValue).max().orElse(1);
        if (byCategory.isEmpty()) {
            categories.getChildren().add(Ui.label("No active incident", "text-muted"));
        }
        byCategory.entrySet().stream().sorted(Map.Entry.<IncidentCategory, Integer>comparingByValue().reversed())
                .forEach(entry -> {
                    HBox head = Ui.row(8, Ui.icon(Icons.category(entry.getKey()), 15, "#98a6bf"),
                            Ui.label(entry.getKey().label(), "text-secondary", "text-small"), Ui.spacer(),
                            Ui.label(String.valueOf(entry.getValue()), "text-strong", "text-primary"));
                    categories.getChildren().add(Ui.col(5, head, Ui.bar(entry.getValue() / (double) max, "accent")));
                });

        int total = d.activeBySeverity().values().stream().mapToInt(Integer::intValue).sum();
        HBox stacked = new HBox(3);
        stacked.setMinHeight(12);
        stacked.setPrefHeight(12);
        VBox legend = new VBox(8);
        for (Severity s : new Severity[] {Severity.CRITICAL, Severity.HIGH, Severity.MODERATE, Severity.LOW}) {
            int count = d.activeBySeverity().getOrDefault(s, 0);
            if (count > 0) {
                Region segment = new Region();
                segment.setStyle("-fx-background-color: " + Ui.severityColor(s) + "; -fx-background-radius: 4;");
                segment.setMinHeight(12);
                segment.prefWidthProperty().bind(stacked.widthProperty().multiply(count / (double) Math.max(1, total)));
                stacked.getChildren().add(segment);
            }
            Region swatch = new Region();
            swatch.getStyleClass().add("legend-swatch");
            swatch.setStyle("-fx-background-color: " + Ui.severityColor(s) + ";");
            legend.getChildren().add(Ui.row(8, swatch, Ui.label(s.label(), "text-secondary", "text-small"), Ui.spacer(),
                    Ui.label(String.valueOf(count), "text-strong", "text-primary")));
        }
        severity.getChildren().addAll(Ui.row(6, Ui.label(String.valueOf(total), "kpi-value"),
                Ui.label("active", "kpi-unit")), stacked, legend);

        List<Integer> hours = d.reportedLast24h();
        int peak = Math.max(1, hours.stream().mapToInt(Integer::intValue).max().orElse(1));
        HBox columns = new HBox(3);
        columns.setAlignment(Pos.BOTTOM_LEFT);
        columns.setMinHeight(120);
        columns.setPrefHeight(120);
        for (int i = 0; i < hours.size(); i++) {
            int value = hours.get(i);
            Region column = new Region();
            column.getStyleClass().add(value == 0 ? "column-empty" : "column");
            column.setMinWidth(4);
            column.setMaxHeight(Region.USE_PREF_SIZE);
            column.setPrefHeight(value == 0 ? 3 : 8 + 104.0 * value / peak);
            HBox.setHgrow(column, Priority.ALWAYS);
            column.setMaxWidth(Double.MAX_VALUE);
            Ui.tip(column, value + " report(s), " + (hours.size() - i - 1) + " h ago");
            columns.getChildren().add(column);
        }
        HBox axis = Ui.row(0, Ui.label("-24 h", "feed-meta"), Ui.spacer(), Ui.label("-12 h", "feed-meta"), Ui.spacer(),
                Ui.label("now", "feed-meta"));
        int sum = hours.stream().mapToInt(Integer::intValue).sum();
        timeline.getChildren().addAll(Ui.row(6, Ui.label(String.valueOf(sum), "kpi-value"), Ui.label("reports", "kpi-unit")),
                columns, axis);
    }

    private void renderServices() {
        services.getChildren().clear();
        SystemStatus status = ctx.state().system.get();
        if (status == null) {
            services.getChildren().add(Ui.label("Waiting for the first health report...", "text-muted"));
            return;
        }
        for (ServiceHealth s : status.services()) {
            String latency = s.latencyMillis() == null ? s.state().name() : Ui.number(s.latencyMillis(), 1) + " ms";
            HBox row = Ui.row(10, Ui.dot(Ui.healthVariant(s.state())),
                    Ui.grow(Ui.col(1, Ui.label(s.name(), "text-primary", "text-small", "text-strong"),
                            Ui.label(s.technology(), "feed-meta"))),
                    Ui.label(latency, "text-secondary", "text-small", "mono"));
            Ui.tip(row, s.detail());
            services.getChildren().add(row);
        }
        StackPane more = new StackPane(Ui.label("Open system monitoring", "text-small"));
        more.setStyle("-fx-cursor: hand;");
        more.setAlignment(Pos.CENTER_LEFT);
        more.setOnMouseClicked(e -> ctx.shell().navigate("monitoring"));
        ((Label) more.getChildren().get(0)).setStyle("-fx-text-fill: #6ea8ff;");
        services.getChildren().add(more);
    }
}
