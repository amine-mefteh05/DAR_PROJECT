package com.resqnet.console.ui.pages;

import atlantafx.base.controls.ToggleSwitch;
import com.resqnet.common.dto.CenterSnapshot;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.Severity;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.console.service.ConsoleState;
import com.resqnet.console.ui.AppContext;
import com.resqnet.console.ui.Icons;
import com.resqnet.console.ui.Page;
import com.resqnet.console.ui.Ui;
import com.resqnet.console.ui.map.MapView;
import javafx.animation.PauseTransition;
import javafx.collections.ListChangeListener;
import javafx.collections.MapChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignA;
import org.kordamp.ikonli.materialdesign2.MaterialDesignC;
import org.kordamp.ikonli.materialdesign2.MaterialDesignF;
import org.kordamp.ikonli.materialdesign2.MaterialDesignM;

/** Live emergency map: incidents, teams (moving in real time), centers and dispatch routes. */
public final class MapPage extends Page {

    private MapView map;
    private final VBox details = new VBox(10);
    private final Label stats = Ui.label("", "text-secondary", "text-small");
    private final PauseTransition debounce = new PauseTransition(Duration.millis(250));
    private String selectedKind;
    private String selectedCode;
    private boolean fitted;

    public MapPage(AppContext ctx) {
        super(ctx);
    }

    @Override
    public String id() {
        return "map";
    }

    @Override
    public String title() {
        return "Live map";
    }

    @Override
    public String subtitle() {
        return "Incidents, field units and dispatch routes, positions streamed over UDP";
    }

    @Override
    public Ikon icon() {
        return MaterialDesignM.MAP_OUTLINE;
    }

    @Override
    protected Node build() {
        ConsoleState state = ctx.state();
        map = new MapView(ctx.mapIcons(), ctx.config().offlineMap());
        map.setOnSelect(this::select);

        VBox layers = new VBox(8, Ui.label("LAYERS", "section-label"),
                layerSwitch("Incidents", "incidents"), layerSwitch("Field units", "teams"),
                layerSwitch("Dispatch routes", "routes"), layerSwitch("Coordination centers", "centers"),
                Ui.hline(), Ui.label("LEGEND", "section-label"),
                legend("#ff4d4f", "Critical incident"), legend("#ff8a3d", "High"), legend("#f5c04a", "Moderate"),
                legend("#3dd68c", "Low / available unit"), legend("#4c8dff", "Unit en route"),
                legend("#b57bff", "Unit on scene"), legend("#2bc7c9", "Unit returning"),
                legend("#ff4d4f", "Radio link lost (blinking)"));
        layers.getStyleClass().add("map-panel");
        layers.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        StackPane.setAlignment(layers, Pos.TOP_LEFT);
        StackPane.setMargin(layers, new Insets(14));

        Button fit = Ui.ghost("Fit all", MaterialDesignF.FIT_TO_SCREEN_OUTLINE);
        fit.setOnAction(e -> map.fitAll());
        HBox statsBar = Ui.row(12, Ui.icon(MaterialDesignA.ACCESS_POINT, 16, "#3dd68c"), stats, fit);
        statsBar.getStyleClass().add("map-panel");
        statsBar.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        StackPane.setAlignment(statsBar, Pos.BOTTOM_LEFT);
        StackPane.setMargin(statsBar, new Insets(14));

        details.getStyleClass().add("map-panel");
        details.setPrefWidth(320);
        details.setMaxWidth(320);
        details.setMaxHeight(Region.USE_PREF_SIZE);
        details.setVisible(false);
        StackPane.setAlignment(details, Pos.TOP_RIGHT);
        StackPane.setMargin(details, new Insets(14));

        StackPane stack = new StackPane(map, layers, statsBar, details);
        StackPane page = new StackPane(stack);
        page.setPadding(new Insets(16, 20, 20, 20));
        page.setStyle("-fx-background-color: -rq-app-bg;");

        debounce.setOnFinished(e -> push());
        state.incidents.addListener((ListChangeListener<IncidentDto>) c -> debounce.playFromStart());
        state.priorities.addListener((MapChangeListener<String, IncidentPriorityDto>) c -> debounce.playFromStart());
        state.positionsVersion.addListener((o, a, b) -> debounce.playFromStart());
        state.centers.addListener((ListChangeListener<CenterSnapshot>) c ->
                map.showCenters(state.centers.stream().map(CenterSnapshot::center).toList()));
        map.showCenters(state.centers.stream().map(CenterSnapshot::center).toList());
        push();
        return page;
    }

    @Override
    public void onShow(Object argument) {
        if (argument instanceof String target && target.contains(":")) {
            String[] parts = target.split(":", 2);
            map.focus(parts[0], parts[1]);
            select(parts[0], parts[1]);
        }
    }

    private void push() {
        ConsoleState state = ctx.state();
        map.showIncidents(state.incidents, state.priorities);
        map.showTeams(state.teams);
        if (!fitted && !state.teams.isEmpty() && !state.incidents.isEmpty()) {
            map.fitAll(); // frame the whole operational area once the first picture is available
            fitted = true;
        }
        long active = state.incidents.stream().filter(IncidentDto::isActive).count();
        long enRoute = state.teams.stream().filter(t -> t.status() == TeamStatus.EN_ROUTE).count();
        long online = state.teams.stream().filter(t -> t.link() == LinkStatus.ONLINE).count();
        stats.setText(active + " active incident(s)  ·  " + enRoute + " unit(s) en route  ·  " + online + "/"
                + state.teams.size() + " units online");
        if (selectedKind != null) {
            renderDetails();
        }
    }

    private ToggleSwitch layerSwitch(String label, String layer) {
        ToggleSwitch toggle = new ToggleSwitch(label);
        toggle.setSelected(true);
        toggle.selectedProperty().addListener((o, a, on) -> map.setLayerVisible(layer, on));
        return toggle;
    }

    private static HBox legend(String color, String text) {
        Region swatch = new Region();
        swatch.getStyleClass().add("legend-swatch");
        swatch.setStyle("-fx-background-color: " + color + ";");
        return Ui.row(8, swatch, Ui.label(text, "text-secondary", "text-small"));
    }

    // ------------------------------------------------------------------ selection details

    private void select(String kind, String code) {
        if ("none".equals(kind)) {
            selectedKind = null;
            details.setVisible(false);
            return;
        }
        selectedKind = kind;
        selectedCode = code;
        renderDetails();
    }

    private void renderDetails() {
        ConsoleState state = ctx.state();
        details.getChildren().clear();
        Button close = new Button(null, Ui.icon(MaterialDesignC.CLOSE, 14));
        close.getStyleClass().add("icon-button");
        close.setOnAction(e -> select("none", ""));
        switch (selectedKind) {
            case "incident" -> state.incident(selectedCode).ifPresent(i -> {
                IncidentPriorityDto p = state.priorities.get(i.code());
                Button allocate = Ui.primary("Allocate resources", MaterialDesignA.ARROW_RIGHT);
                allocate.setOnAction(e -> ctx.shell().navigate("allocation", i.code()));
                Button open = Ui.ghost("Details", null);
                open.setOnAction(e -> ctx.shell().navigate("incidents", i.code()));
                details.getChildren().addAll(
                        Ui.row(10, Ui.toneIcon(Icons.category(i.category()), tone(i.severity()), 18, "type-icon"),
                                Ui.grow(Ui.col(2, Ui.label(i.code(), "code-text"), Ui.label(i.category().label(), "text-muted", "text-small"))),
                                close),
                        wrap(Ui.label(i.title(), "card-title")),
                        Ui.row(6, Ui.severityBadge(i.severity()), Ui.incidentStatusBadge(i.status())),
                        info("Address", i.address() == null ? "-" : i.address()),
                        info("Victims", String.valueOf(i.estimatedVictims())),
                        info("Waiting", Ui.elapsed(i.reportedAt()) + " (" + i.centerCode() + ")"),
                        info("Teams", i.engagedTeams().isEmpty() ? "none engaged" : String.join(", ", i.engagedTeams())),
                        info("Triage", p == null ? "pending" : "#" + p.rank() + " · " + Ui.number(p.score(), 0) + "/100"),
                        Ui.row(8, allocate, open));
            });
            case "team" -> state.team(selectedCode).ifPresent(t -> {
                Button open = Ui.ghost("Open in teams", null);
                open.setOnAction(e -> ctx.shell().navigate("teams", t.code()));
                details.getChildren().addAll(
                        Ui.row(10, Ui.toneIcon(Icons.teamType(t.type()), "info", 18, "type-icon"),
                                Ui.grow(Ui.col(2, Ui.label(t.code(), "code-text"), Ui.label(t.type().label(), "text-muted", "text-small"))),
                                close),
                        wrap(Ui.label(t.name(), "card-title")),
                        Ui.row(6, Ui.teamStatusBadge(t.status()), Ui.badge(t.centerCode(), "outline")),
                        Ui.linkIndicator(t.link(), t.lastHeartbeatAt()),
                        info("Mission", t.activeIncidentCode() == null ? "none" : t.activeIncidentCode()),
                        info("Crew", t.crewSize() + " responders"),
                        info("Position", t.position().toString()),
                        info("Missions 24 h", String.valueOf(t.missionsLast24h())),
                        open);
            });
            case "center" -> state.centers.stream().filter(c -> c.center().code().equals(selectedCode)).findFirst()
                    .ifPresent(c -> {
                        Button open = Ui.ghost("Coordination centers", null);
                        open.setOnAction(e -> ctx.shell().navigate("centers"));
                        details.getChildren().addAll(
                                Ui.row(10, Ui.grow(Ui.col(2, Ui.label(c.center().code(), "code-text"),
                                        wrap(Ui.label(c.center().name(), "card-title")))), close),
                                info("Active incidents", c.activeIncidents() + " (" + c.criticalIncidents() + " critical)"),
                                info("Teams available", c.teamsAvailable() + " / " + c.teamsTotal()),
                                info("Operators online", String.valueOf(c.operatorsOnline())),
                                open);
                    });
            default -> {
            }
        }
        details.setVisible(!details.getChildren().isEmpty());
    }

    private static String tone(Severity severity) {
        String tone = Ui.severityTone(severity);
        return tone.equals("moderate") ? "warning" : tone.equals("low") ? "success" : tone;
    }

    private static HBox info(String label, String value) {
        Label v = Ui.label(value, "text-primary", "text-small");
        v.setWrapText(true);
        Label k = Ui.label(label, "text-muted", "text-small");
        k.setMinWidth(92);
        return Ui.row(8, k, Ui.grow(v));
    }

    private static Label wrap(Label label) {
        label.setWrapText(true);
        return label;
    }
}
