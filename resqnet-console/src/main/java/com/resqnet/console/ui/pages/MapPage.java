package com.resqnet.console.ui.pages;

import com.resqnet.common.dto.CenterSnapshot;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.console.service.ConsoleState;
import com.resqnet.console.ui.AppContext;
import com.resqnet.console.ui.Icons;
import com.resqnet.console.ui.Page;
import com.resqnet.console.ui.Ui;
import java.util.LinkedHashMap;
import java.util.Map;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignC;
import org.kordamp.ikonli.materialdesign2.MaterialDesignF;
import org.kordamp.ikonli.materialdesign2.MaterialDesignM;

/** Map of incidents, rescue teams (moving in real time), coordination centers and dispatch routes. */
public final class MapPage extends Page {

    private final StackPane host = new StackPane();
    private final VBox details = new VBox(12);
    private final Label summary = Ui.label("", "text-secondary", "text-small");
    private final Map<String, CheckBox> layers = new LinkedHashMap<>();
    private String selectedKind;
    private String selectedCode;

    public MapPage(AppContext ctx) {
        super(ctx);
    }

    @Override
    public String id() {
        return "map";
    }

    @Override
    public String title() {
        return "Map";
    }

    @Override
    public String subtitle() {
        return "Incidents, rescue teams and dispatch routes in real time";
    }

    @Override
    public Ikon icon() {
        return MaterialDesignM.MAP_OUTLINE;
    }

    @Override
    protected Node build() {
        VBox legend = new VBox(7, Ui.overline("Show"),
                layer("Incidents", "incidents"), layer("Rescue teams", "teams"),
                layer("Dispatch routes", "routes"), layer("Coordination centers", "centers"),
                spaced(Ui.overline("Incidents, by severity")),
                swatch("circle sev-4", "Critical"), swatch("circle sev-3", "High"),
                swatch("circle sev-2", "Moderate"), swatch("circle sev-1", "Low"),
                swatch("awaiting", "Dashed ring: awaiting dispatch"),
                spaced(Ui.overline("Rescue teams")),
                swatch("square unit-available", "Available"), swatch("square unit-committed", "En route or on scene"),
                swatch("square unit-returning", "Returning to base"), swatch("square unit-out", "Out of service"),
                swatch("square unit-lost", "Signal lost"), swatch("route", "Route to the incident"));
        legend.getStyleClass().add("map-panel");
        legend.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        StackPane.setAlignment(legend, Pos.TOP_LEFT);
        StackPane.setMargin(legend, new Insets(16));

        Button fit = Ui.small(Ui.secondary("Show all", MaterialDesignF.FIT_TO_SCREEN_OUTLINE));
        fit.setOnAction(e -> ctx.map().fitAll());
        HBox status = Ui.row(14, summary, fit);
        status.getStyleClass().add("map-panel");
        status.setPadding(new Insets(8, 10, 8, 14));
        status.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        StackPane.setAlignment(status, Pos.BOTTOM_LEFT);
        StackPane.setMargin(status, new Insets(16));

        details.getStyleClass().add("map-panel");
        details.setPrefWidth(330);
        details.setMaxWidth(330);
        details.setMaxHeight(Region.USE_PREF_SIZE);
        details.setVisible(false);
        StackPane.setAlignment(details, Pos.TOP_RIGHT);
        StackPane.setMargin(details, new Insets(16));

        host.getChildren().addAll(legend, status, details);
        host.getStyleClass().add("map-host");
        ctx.map().onUpdate(this::refresh);
        ctx.state().centers.addListener((javafx.collections.ListChangeListener<CenterSnapshot>) c -> refresh());
        refresh();
        return host;
    }

    @Override
    public void onShow(Object argument) {
        layers.forEach((name, box) -> ctx.map().setLayerVisible(name, box.isSelected()));
        ctx.map().attach(host, this::select, false);
        if (argument instanceof String target && target.contains(":")) {
            String[] parts = target.split(":", 2);
            ctx.map().focus(parts[0], parts[1]);
            select(parts[0], parts[1]);
        }
    }

    private CheckBox layer(String label, String name) {
        CheckBox box = new CheckBox(label);
        box.setSelected(true);
        box.selectedProperty().addListener((o, a, on) -> ctx.map().setLayerVisible(name, on));
        layers.put(name, box);
        return box;
    }

    private static Node spaced(Node node) {
        VBox.setMargin(node, new Insets(8, 0, 0, 0));
        return node;
    }

    private static HBox swatch(String classes, String text) {
        Region swatch = new Region();
        swatch.getStyleClass().add("swatch");
        swatch.getStyleClass().addAll(classes.split(" "));
        HBox box = Ui.row(9, Ui.width(new StackPane(swatch), 16), Ui.label(text, "text-secondary", "text-small"));
        return box;
    }

    private void refresh() {
        ConsoleState state = ctx.state();
        long open = state.incidents.stream().filter(IncidentDto::isActive).count();
        long awaiting = state.incidents.stream().filter(i -> i.status() == IncidentStatus.REPORTED).count();
        long enRoute = state.teams.stream().filter(t -> t.status() == TeamStatus.EN_ROUTE).count();
        long online = state.teams.stream().filter(t -> t.link() == LinkStatus.ONLINE).count();
        summary.setText(open + " open incident" + (open == 1 ? "" : "s") + " (" + awaiting + " awaiting dispatch)  ·  "
                + enRoute + " team" + (enRoute == 1 ? "" : "s") + " en route  ·  " + online + " of " + state.teams.size()
                + " units online");
        if (selectedKind != null) {
            renderDetails();
        }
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
        Button close = Ui.iconButton(MaterialDesignC.CLOSE, "Close");
        close.setOnAction(e -> select("none", ""));
        switch (selectedKind) {
            case "incident" -> state.incident(selectedCode).ifPresent(i -> {
                IncidentPriorityDto p = state.priorities.get(i.code());
                GridPane facts = Ui.facts(92);
                Ui.fact(facts, "Location", Ui.place(i));
                Ui.fact(facts, "Casualties", i.estimatedVictims() + " estimated");
                Ui.fact(facts, "Elapsed", Ui.elapsed(i.reportedAt()) + " since report");
                Ui.fact(facts, "Teams", i.engagedTeams().isEmpty() ? "None assigned" : String.join(", ", i.engagedTeams()));
                Ui.fact(facts, "Priority", p == null ? "Not ranked yet" : "#" + p.rank() + " of open incidents");
                boolean mine = i.centerCode().equals(ctx.backend().centerCode());
                Button allocate = Ui.small(Ui.primary("Allocate teams", null));
                allocate.setOnAction(e -> ctx.shell().navigate("allocation", i.code()));
                allocate.setDisable(!i.isActive() || !mine);
                Button open = Ui.small(Ui.secondary("Incident details", null));
                open.setOnAction(e -> ctx.shell().navigate("incidents", i.code()));
                details.getChildren().addAll(
                        header(Ui.row(8, Ui.code(i.code()), Ui.tag(i.centerCode(), "code")), close),
                        Ui.wrapped(i.title(), "text-large"),
                        Ui.row(14, Ui.severity(i.severity()), Ui.incidentStatus(i.status())),
                        facts, new FlowPane(8, 8, allocate, open));
            });
            case "team" -> state.team(selectedCode).ifPresent(t -> {
                GridPane facts = Ui.facts(92);
                Ui.fact(facts, "Status", Ui.teamStatus(t.status()));
                Ui.fact(facts, "Radio", Ui.linkStatus(t.link(), t.lastHeartbeatAt()));
                Ui.fact(facts, "Assignment", t.activeIncidentCode() == null ? "None" : t.activeIncidentCode());
                Ui.fact(facts, "Crew", t.crewSize() + " responders");
                Ui.fact(facts, "Missions", t.missionsLast24h() + " in the last 24 h");
                Button open = Ui.small(Ui.secondary("Team details", null));
                open.setOnAction(e -> ctx.shell().navigate("teams", t.code()));
                details.getChildren().addAll(
                        header(Ui.row(8, Ui.icon(Icons.teamType(t.type()), 16), Ui.code(t.code()),
                                Ui.tag(t.centerCode(), "code")), close),
                        Ui.wrapped(t.name(), "text-large"),
                        Ui.label(t.type().label(), "text-muted", "text-small"),
                        facts, open);
            });
            case "center" -> state.centers.stream().filter(c -> c.center().code().equals(selectedCode)).findFirst()
                    .ifPresent(c -> {
                        GridPane facts = Ui.facts(118);
                        Ui.fact(facts, "Open incidents", c.activeIncidents() + (c.criticalIncidents() > 0
                                ? " (" + c.criticalIncidents() + " critical)" : ""));
                        Ui.fact(facts, "Teams available", c.teamsAvailable() + " of " + c.teamsTotal());
                        Ui.fact(facts, "Operators on duty", String.valueOf(c.operatorsOnline()));
                        Ui.fact(facts, "Phone", c.center().phone());
                        Button open = Ui.small(Ui.secondary("Coordination centers", null));
                        open.setOnAction(e -> ctx.shell().navigate("centers"));
                        details.getChildren().addAll(
                                header(Ui.code(c.center().code()), close),
                                Ui.wrapped(c.center().name(), "text-large"), facts, open);
                    });
            default -> {
            }
        }
        details.setVisible(!details.getChildren().isEmpty());
    }

    private static HBox header(Node left, Button close) {
        HBox header = Ui.row(8, left, Ui.spacer(), close);
        VBox.setMargin(header, new Insets(-6, -8, -4, 0));
        return header;
    }
}
