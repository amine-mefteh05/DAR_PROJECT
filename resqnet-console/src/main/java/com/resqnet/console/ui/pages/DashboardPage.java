package com.resqnet.console.ui.pages;

import com.resqnet.common.dto.DashboardSnapshot;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.dto.SystemEventDto;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.Severity;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.common.model.TeamType;
import com.resqnet.console.service.ConsoleState;
import com.resqnet.console.ui.AppContext;
import com.resqnet.console.ui.Icons;
import com.resqnet.console.ui.Page;
import com.resqnet.console.ui.Ui;
import com.resqnet.console.ui.Ui.Tone;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.collections.ListChangeListener;
import javafx.collections.MapChangeListener;
import javafx.geometry.HPos;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignC;
import org.kordamp.ikonli.materialdesign2.MaterialDesignV;

/**
 * Overview: what is happening, where, which resources are free and what needs an action now. Figures come
 * from the live console state (kept current by JMS events); only the average response time is computed by
 * the server.
 */
public final class DashboardPage extends Page {

    /** Journal sources shown to operators; technical sources stay on the monitoring page. */
    private static final Set<String> OPERATIONAL_SOURCES = Set.of("OPERATOR", "FIELD", "UDP", "SIMULATION");
    private static final String[] LAYERS = {"incidents", "teams", "routes", "centers"};

    /** Below this page width the figures wrap on two rows and the columns stack. */
    private static final double NARROW = 1100;

    private final GridPane strip = new GridPane();
    private final VBox attention = new VBox();
    private final VBox activity = new VBox();
    private final GridPane resources = new GridPane();
    private final StackPane mapHost = new StackPane();
    private final StackPane columnsHost = new StackPane();
    private VBox attentionPanel;
    private VBox activityPanel;
    private VBox mapPanel;
    private VBox resourcesPanel;
    private VBox[] cells = new VBox[0];
    private boolean narrow;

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
        return "Current situation across the three coordination centers";
    }

    @Override
    public Ikon icon() {
        return MaterialDesignV.VIEW_DASHBOARD_OUTLINE;
    }

    @Override
    protected Node build() {
        ConsoleState state = ctx.state();
        strip.getStyleClass().add("strip");

        attentionPanel = Ui.panel("Incidents requiring attention", "Open incidents of every center, highest priority first",
                Ui.link("All incidents", () -> ctx.shell().navigate("incidents")), attention);
        activityPanel = Ui.panel("Recent activity", "Operations and field reports of the three centers", null, activity);

        mapHost.getStyleClass().add("map-host");
        mapHost.setMinHeight(280);
        mapHost.setPrefHeight(330);
        mapPanel = Ui.panel("Situation map", null, Ui.link("Open the map", () -> ctx.shell().navigate("map")), mapHost);
        configureResources();
        resourcesPanel = Ui.panel("Rescue resources", "Teams of the three centers, by type", null,
                Ui.body(10, resources, Ui.wrapped("Available includes teams returning to base: they can be redirected.",
                        "form-hint")));

        VBox page = new VBox(20, strip, columnsHost);
        page.getStyleClass().add("page");
        page.widthProperty().addListener((o, a, width) -> {
            boolean now = width.doubleValue() < NARROW;
            if (now != narrow) {
                narrow = now;
                layoutStrip();
                layoutColumns();
            }
        });
        layoutColumns();

        state.incidents.addListener((ListChangeListener<IncidentDto>) c -> {
            renderStrip();
            renderAttention();
        });
        state.priorities.addListener((MapChangeListener<String, IncidentPriorityDto>) c -> renderAttention());
        state.teams.addListener((ListChangeListener<TeamDto>) c -> {
            renderStrip();
            renderResources();
        });
        state.journal.addListener((ListChangeListener<SystemEventDto>) c -> renderActivity());
        state.dashboard.addListener((o, a, b) -> renderStrip());
        Timeline ages = new Timeline(new KeyFrame(Duration.seconds(30), e -> {
            renderStrip();
            renderAttention();
        }));
        ages.setCycleCount(Timeline.INDEFINITE);
        ages.play();

        renderStrip();
        renderAttention();
        renderActivity();
        renderResources();

        ScrollPane scroll = new ScrollPane(page);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("page-scroll");
        return scroll;
    }

    @Override
    public void onShow(Object argument) {
        for (String layer : LAYERS) {
            ctx.map().setLayerVisible(layer, true);
        }
        ctx.map().attach(mapHost, this::onMapSelect, true);
        ctx.state().refreshDashboard();
    }

    private void onMapSelect(String kind, String code) {
        switch (kind) {
            case "incident" -> ctx.shell().navigate("incidents", code);
            case "team" -> ctx.shell().navigate("teams", code);
            case "center" -> ctx.shell().navigate("centers");
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------ situation strip

    private void renderStrip() {
        ConsoleState state = ctx.state();
        List<IncidentDto> open = state.incidents.stream().filter(IncidentDto::isActive).toList();
        long critical = open.stream().filter(i -> i.severity() == Severity.CRITICAL).count();
        List<IncidentDto> awaiting = open.stream().filter(i -> i.status() == IncidentStatus.REPORTED).toList();
        Instant oldest = awaiting.stream().map(IncidentDto::reportedAt).min(Comparator.naturalOrder()).orElse(null);
        long total = state.teams.size();
        long available = state.teams.stream().filter(t -> bucket(t).equals("available")).count();
        long outOfService = state.teams.stream().filter(t -> t.status() == TeamStatus.OUT_OF_SERVICE).count();
        long enRoute = state.teams.stream().filter(t -> t.status() == TeamStatus.EN_ROUTE).count();
        long onScene = state.teams.stream().filter(t -> t.status() == TeamStatus.ON_SCENE).count();
        long online = state.teams.stream().filter(t -> t.link() == LinkStatus.ONLINE).count();
        long lost = state.teams.stream().filter(t -> t.link() == LinkStatus.LOST).count();
        DashboardSnapshot d = state.dashboard.get();

        VBox dispatch = Ui.figure("Awaiting dispatch", String.valueOf(awaiting.size()), null,
                awaiting.isEmpty() ? "Every open incident has a team" : "Longest wait " + Ui.elapsed(oldest),
                awaiting.isEmpty() ? Tone.OK : Tone.ATTENTION);
        dispatch.getStyleClass().add("clickable");
        dispatch.setOnMouseClicked(e -> ctx.shell().navigate("allocation"));
        Ui.tip(dispatch, "Open resource allocation");

        cells = new VBox[] {
                Ui.figure("Open incidents", String.valueOf(open.size()), null,
                        critical == 0 ? "None critical" : critical + " critical", critical > 0 ? Tone.CRITICAL : null),
                dispatch,
                Ui.figure("Teams available", String.valueOf(available), "of " + total,
                        outOfService == 0 ? "All teams in service" : outOfService + " out of service", null),
                Ui.figure("Teams committed", String.valueOf(enRoute + onScene), null,
                        enRoute + " en route · " + onScene + " on scene", null),
                Ui.figure("Field units online", String.valueOf(online), "of " + total,
                        lost == 0 ? "All radio links working" : lost + " unit" + (lost > 1 ? "s" : "") + " unreachable",
                        lost > 0 ? Tone.CRITICAL : null),
                Ui.figure("Average response", d == null || d.avgResponseMinutes() == null ? "–"
                        : Ui.number(d.avgResponseMinutes(), 1), "min", "Dispatch to arrival, last 24 h", null)};
        layoutStrip();
    }

    /** One row of figures, or two rows of three on narrow windows (nothing is truncated or dropped). */
    private void layoutStrip() {
        strip.getChildren().clear();
        strip.getColumnConstraints().clear();
        int columns = narrow ? 3 : Math.max(1, cells.length);
        for (int c = 0; c < columns; c++) {
            ColumnConstraints constraints = new ColumnConstraints();
            constraints.setPercentWidth(100.0 / columns);
            strip.getColumnConstraints().add(constraints);
        }
        for (int k = 0; k < cells.length; k++) {
            VBox cell = cells[k];
            cell.getStyleClass().removeAll("last", "upper", "last-in-row");
            int column = k % columns;
            int row = k / columns;
            if (column == columns - 1 || k == cells.length - 1) {
                cell.getStyleClass().add("last-in-row");
            }
            if (row == 0 && cells.length > columns) {
                cell.getStyleClass().add("upper");
            }
            strip.add(cell, column, row);
        }
    }

    /**
     * Wide: incidents and activity on the left, map and resources on the right. Narrow: one column in order of
     * operational importance (incidents, then map and resources side by side, then activity).
     */
    private void layoutColumns() {
        if (narrow) {
            resourcesPanel.setMinWidth(340);
            resourcesPanel.setPrefWidth(380);
            resourcesPanel.setMaxWidth(420);
            HBox.setHgrow(mapPanel, Priority.ALWAYS);
            HBox geography = new HBox(20, mapPanel, resourcesPanel);
            columnsHost.getChildren().setAll(new VBox(20, attentionPanel, geography, activityPanel));
        } else {
            resourcesPanel.setMinWidth(Region.USE_COMPUTED_SIZE);
            resourcesPanel.setPrefWidth(Region.USE_COMPUTED_SIZE);
            resourcesPanel.setMaxWidth(Double.MAX_VALUE);
            VBox left = new VBox(20, attentionPanel, activityPanel);
            HBox.setHgrow(left, Priority.ALWAYS);
            VBox right = new VBox(20, mapPanel, resourcesPanel);
            right.setMinWidth(360);
            right.setMaxWidth(600);
            right.prefWidthProperty().bind(columnsHost.widthProperty().multiply(0.36));
            columnsHost.getChildren().setAll(new HBox(20, left, right));
        }
    }

    // ------------------------------------------------------------------ incidents requiring attention

    private void renderAttention() {
        ConsoleState state = ctx.state();
        List<IncidentDto> open = state.incidents.stream().filter(IncidentDto::isActive)
                .sorted(Comparator.comparingInt((IncidentDto i) -> rank(i.code()))
                        .thenComparing(i -> -i.severity().level())
                        .thenComparing(IncidentDto::reportedAt))
                .limit(7).toList();
        attention.getChildren().clear();
        if (open.isEmpty()) {
            attention.getChildren().add(Ui.empty(MaterialDesignC.CHECK_CIRCLE_OUTLINE, "No open incident",
                    "New reports appear here, highest priority first."));
            return;
        }
        HBox header = new HBox(12, Ui.width(Ui.overline("#"), 22), Ui.grow(Ui.overline("Incident")),
                Ui.width(Ui.overline("Status"), 150), Ui.width(Ui.overline("Elapsed"), 72), Ui.width(new Region(), 76));
        header.getStyleClass().add("list-header");
        attention.getChildren().add(header);
        for (int k = 0; k < open.size(); k++) {
            attention.getChildren().add(attentionRow(open.get(k), k == open.size() - 1));
        }
    }

    private Node attentionRow(IncidentDto i, boolean last) {
        IncidentPriorityDto p = ctx.state().priorities.get(i.code());
        boolean mine = i.centerCode().equals(ctx.backend().centerCode());
        Label rank = Ui.width(Ui.label(p == null ? "–" : String.valueOf(p.rank()), "code-text"), 22);

        Label title = Ui.label(i.title(), "text-strong");
        title.setMinWidth(0);
        Label where = Ui.label(Ui.place(i) + " · " + i.centerCode(), "text-muted", "text-small");
        where.setMinWidth(0);
        VBox main = Ui.col(3, title, Ui.row(8, Ui.code(i.code(), "text-xsmall"), where));
        HBox.setHgrow(main, Priority.ALWAYS);
        main.setMinWidth(0);

        Label teams = i.engagedTeams().isEmpty()
                ? Ui.label("No team assigned", "text-attention", "text-small")
                : Ui.label(String.join(", ", i.engagedTeams()), "code-text", "text-xsmall");
        VBox status = Ui.width(Ui.col(4, Ui.incidentStatus(i.status()), teams), 150);
        VBox elapsed = Ui.width(Ui.col(1, Ui.label(Ui.elapsed(i.reportedAt()), "mono", "text-small"),
                Ui.label("since report", "text-muted", "text-xsmall")), 72);

        Button action;
        if (i.status() == IncidentStatus.REPORTED && mine) {
            action = Ui.small(Ui.primary("Allocate", null));
            action.setOnAction(e -> ctx.shell().navigate("allocation", i.code()));
        } else {
            action = Ui.small(Ui.secondary("View", null));
            action.setOnAction(e -> ctx.shell().navigate("incidents", i.code()));
        }
        Ui.stopClicks(action);
        HBox actionBox = Ui.width(new HBox(action), 76);
        actionBox.setAlignment(Pos.CENTER_RIGHT);

        HBox content = new HBox(12, rank, main, status, elapsed, actionBox);
        content.getStyleClass().add("row-content");
        HBox row = new HBox(Ui.severityBar(i.severity()), Ui.grow(content));
        row.getStyleClass().addAll("list-row", "flush", "clickable");
        if (last) {
            row.getStyleClass().add("last");
        }
        row.setOnMouseClicked(e -> ctx.shell().navigate("incidents", i.code()));
        Ui.tip(row, i.severity().label() + " severity" + (p == null ? "" : ". Priority " + p.rank() + ": " + p.rationale()));
        return row;
    }

    // ------------------------------------------------------------------ recent activity

    private void renderActivity() {
        activity.getChildren().clear();
        List<SystemEventDto> journal = ctx.state().journal;
        // A unit's first contact after a server start is not news; a restored link is, when it had been lost.
        List<SystemEventDto> entries = journal.stream()
                .filter(e -> OPERATIONAL_SOURCES.contains(e.source()) && !e.type().startsWith("SERVICE_"))
                .filter(e -> !"LINK_RESTORED".equals(e.type()) || journal.stream().anyMatch(lost ->
                        "LINK_LOST".equals(lost.type()) && lost.id() < e.id() && java.util.Objects.equals(lost.refCode(),
                                e.refCode())))
                .limit(8).toList();
        if (entries.isEmpty()) {
            activity.getChildren().add(Ui.empty(null, "No recent activity",
                    "Reports, dispatches and field updates of every center appear here as they happen."));
            return;
        }
        for (int k = 0; k < entries.size(); k++) {
            SystemEventDto e = entries.get(k);
            Region bar = new Region();
            bar.getStyleClass().addAll("level-bar", Ui.tone(e.level()).css());
            bar.setMaxHeight(Double.MAX_VALUE);
            Label message = Ui.wrapped(e.message(), "text-small");
            Label meta = Ui.label(sourceName(e.source()) + (e.centerCode() == null ? "" : " · " + e.centerCode()),
                    "text-muted", "text-xsmall");
            HBox content = new HBox(12, Ui.width(Ui.label(Ui.time(e.at()), "code-text", "text-xsmall"), 38),
                    Ui.grow(Ui.col(2, message, meta)));
            content.setAlignment(Pos.TOP_LEFT);
            content.getStyleClass().add("row-content");
            HBox row = new HBox(bar, Ui.grow(content));
            row.getStyleClass().addAll("list-row", "flush");
            if (k == entries.size() - 1) {
                row.getStyleClass().add("last");
            }
            activity.getChildren().add(row);
        }
    }

    private static String sourceName(String source) {
        return switch (source) {
            case "OPERATOR" -> "Operator";
            case "FIELD" -> "Field unit";
            case "UDP" -> "Unit tracking";
            case "SIMULATION" -> "Simulation";
            default -> source;
        };
    }

    // ------------------------------------------------------------------ resources by team type

    private void configureResources() {
        ColumnConstraints type = new ColumnConstraints();
        type.setHgrow(Priority.ALWAYS);
        resources.getColumnConstraints().add(type);
        for (int k = 0; k < 3; k++) {
            ColumnConstraints number = new ColumnConstraints(80);
            number.setHalignment(HPos.RIGHT);
            resources.getColumnConstraints().add(number);
        }
        resources.setVgap(9);
    }

    private void renderResources() {
        resources.getChildren().clear();
        resources.addRow(0, Ui.overline("Team type"), Ui.overline("Available"), Ui.overline("Committed"),
                Ui.overline("Unavailable"));
        int row = 1;
        int[] totals = new int[3];
        for (TeamType type : TeamType.values()) {
            List<TeamDto> teams = ctx.state().teams.stream().filter(t -> t.type() == type).toList();
            if (teams.isEmpty()) {
                continue;
            }
            int[] counts = counts(teams);
            for (int k = 0; k < 3; k++) {
                totals[k] += counts[k];
            }
            resources.addRow(row++, Ui.row(8, Ui.icon(Icons.teamType(type), 15, "icon-muted"), Ui.label(type.label())),
                    number(counts[0], counts[0] == 0), number(counts[1], false), number(counts[2], false));
        }
        Region rule = Ui.rule();
        resources.add(rule, 0, row++, 4, 1);
        resources.addRow(row, Ui.label("All teams", "text-strong"), number(totals[0], totals[0] == 0),
                number(totals[1], false), number(totals[2], false));
    }

    private static int[] counts(List<TeamDto> teams) {
        int[] counts = new int[3];
        for (TeamDto t : teams) {
            switch (bucket(t)) {
                case "available" -> counts[0]++;
                case "committed" -> counts[1]++;
                default -> counts[2]++;
            }
        }
        return counts;
    }

    /** Exclusive classification of a team for resource figures. */
    static String bucket(TeamDto t) {
        if (t.status() == TeamStatus.OUT_OF_SERVICE || t.link() != LinkStatus.ONLINE) {
            return "unavailable";
        }
        if (t.status() == TeamStatus.EN_ROUTE || t.status() == TeamStatus.ON_SCENE) {
            return "committed";
        }
        return "available";
    }

    private static Label number(int value, boolean alarming) {
        Label label = Ui.label(String.valueOf(value), "mono");
        if (alarming) {
            label.getStyleClass().addAll("text-critical", "text-strong");
            Ui.tip(label, "No team of this type can be dispatched right now");
        }
        return label;
    }

    // ------------------------------------------------------------------ helpers

    private int rank(String code) {
        IncidentPriorityDto p = ctx.state().priorities.get(code);
        return p == null ? 999 : p.rank();
    }
}
