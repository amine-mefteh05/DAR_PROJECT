package com.resqnet.console.ui.pages;

import atlantafx.base.controls.CustomTextField;
import com.resqnet.common.dto.AgentLinkDto;
import com.resqnet.common.dto.NewTeamRequest;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.common.model.TeamType;
import com.resqnet.console.service.Async;
import com.resqnet.console.service.ConsoleState;
import com.resqnet.console.ui.AppContext;
import com.resqnet.console.ui.Icons;
import com.resqnet.console.ui.Page;
import com.resqnet.console.ui.Ui;
import com.resqnet.console.ui.dialogs.Dialogs;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignA;
import org.kordamp.ikonli.materialdesign2.MaterialDesignB;
import org.kordamp.ikonli.materialdesign2.MaterialDesignC;
import org.kordamp.ikonli.materialdesign2.MaterialDesignM;
import org.kordamp.ikonli.materialdesign2.MaterialDesignP;
import org.kordamp.ikonli.materialdesign2.MaterialDesignW;

/** Rescue-team management: live fleet status, radio links and fleet changes (supervisors). */
public final class TeamsPage extends Page {

    private final FlowPane grid = new FlowPane(14, 14);
    private final CustomTextField search = new CustomTextField();
    private final ToggleGroup filter = new ToggleGroup();
    private final HBox counters = new HBox(8);
    private String signature = "";
    private String highlighted;

    public TeamsPage(AppContext ctx) {
        super(ctx);
    }

    @Override
    public String id() {
        return "teams";
    }

    @Override
    public String title() {
        return "Rescue teams";
    }

    @Override
    public String subtitle() {
        return "Fleet of the three coordination centers, radio links supervised over UDP";
    }

    @Override
    public Ikon icon() {
        return MaterialDesignA.ACCOUNT_GROUP_OUTLINE;
    }

    @Override
    protected Node build() {
        ConsoleState state = ctx.state();
        search.setPromptText("Search code, name, center...");
        search.setLeft(Ui.icon(MaterialDesignM.MAGNIFY, 16));
        search.setPrefWidth(260);
        search.textProperty().addListener((o, a, b) -> render(true));
        HBox chips = new HBox(6);
        for (String f : new String[] {"All", "Available", "Engaged", "Link lost", "My center"}) {
            ToggleButton chip = Ui.chip(f, filter);
            chips.getChildren().add(chip);
            chip.setSelected(f.equals("All"));
        }
        filter.selectedToggleProperty().addListener((o, a, b) -> {
            if (b == null) {
                a.setSelected(true);
            }
            render(true);
        });
        Button register = Ui.primary("Register team", MaterialDesignP.PLUS);
        register.setDisable(!ctx.backend().isSupervisor());
        if (!ctx.backend().isSupervisor()) {
            Ui.tip(register, "Fleet management is reserved to supervisors");
        }
        register.setOnAction(e -> registerTeam());
        HBox toolbar = Ui.row(10, search, chips, Ui.spacer(), register);

        grid.setPadding(new Insets(2));
        ScrollPane scroll = new ScrollPane(grid);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("page-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        VBox page = new VBox(14, toolbar, counters, scroll);
        page.getStyleClass().add("page");

        state.teams.addListener((ListChangeListener<TeamDto>) c -> render(false));
        state.links.addListener((ListChangeListener<AgentLinkDto>) c -> render(false));
        Timeline ages = new Timeline(new KeyFrame(Duration.seconds(2), e -> render(true)));
        ages.setCycleCount(Timeline.INDEFINITE);
        ages.play();
        render(true);
        return page;
    }

    @Override
    public void onShow(Object argument) {
        if (argument instanceof String code) {
            highlighted = code;
            filter.getToggles().stream().filter(t -> "All".equals(t.getUserData())).findFirst()
                    .ifPresent(t -> t.setSelected(true));
            render(true);
        }
    }

    /** Rebuilds the cards when something visible changed (positions alone do not trigger a rebuild). */
    private void render(boolean force) {
        ConsoleState state = ctx.state();
        String sig = state.teams.stream().map(t -> t.code() + t.status() + t.link() + t.activeIncidentCode())
                .collect(Collectors.joining("|"));
        if (!force && sig.equals(signature)) {
            return;
        }
        signature = sig;
        String text = search.getText() == null ? "" : search.getText().toLowerCase(Locale.ROOT);
        String f = filter.getSelectedToggle() == null ? "All" : (String) filter.getSelectedToggle().getUserData();
        List<TeamDto> visible = state.teams.stream()
                .filter(t -> switch (f) {
                    case "Available" -> t.status().isDispatchable() && t.link() == LinkStatus.ONLINE;
                    case "Engaged" -> t.status().isEngaged();
                    case "Link lost" -> t.link() != LinkStatus.ONLINE;
                    case "My center" -> t.centerCode().equals(ctx.backend().centerCode());
                    default -> true;
                })
                .filter(t -> text.isEmpty() || (t.code() + " " + t.name() + " " + t.centerCode() + " " + t.type().label())
                        .toLowerCase(Locale.ROOT).contains(text))
                .toList();
        grid.getChildren().setAll(visible.stream().map(this::card).toList());
        if (visible.isEmpty()) {
            grid.getChildren().add(Ui.emptyState(MaterialDesignA.ACCOUNT_SEARCH_OUTLINE, "No team matches",
                    "Change the filter or the search text."));
        }
        counters.getChildren().setAll(
                counter("Available", state.teams.stream().filter(t -> t.status() == TeamStatus.AVAILABLE).count(), "low"),
                counter("En route", state.teams.stream().filter(t -> t.status() == TeamStatus.EN_ROUTE).count(), "info"),
                counter("On scene", state.teams.stream().filter(t -> t.status() == TeamStatus.ON_SCENE).count(), "violet"),
                counter("Returning", state.teams.stream().filter(t -> t.status() == TeamStatus.RETURNING).count(), "teal"),
                counter("Out of service", state.teams.stream().filter(t -> t.status() == TeamStatus.OUT_OF_SERVICE).count(), "neutral"),
                counter("Radio link lost", state.teams.stream().filter(t -> t.link() == LinkStatus.LOST).count(), "critical"));
    }

    private static Label counter(String label, long count, String variant) {
        return Ui.badge(label + "  " + count, variant);
    }

    private VBox card(TeamDto t) {
        String tone = switch (t.status()) {
            case AVAILABLE -> "success";
            case EN_ROUTE -> "info";
            case ON_SCENE -> "violet";
            case RETURNING -> "info";
            case OUT_OF_SERVICE -> "neutral";
        };
        HBox head = Ui.row(12, Ui.toneIcon(Icons.teamType(t.type()), tone, 21, "type-icon"),
                Ui.grow(Ui.col(2, Ui.label(t.code(), "code-text", "text-strong"), Ui.label(t.name(), "text-secondary", "text-small"))),
                Ui.teamStatusBadge(t.status()));

        Optional<AgentLinkDto> link = ctx.state().link(t.code());
        HBox meta = Ui.row(8, Ui.badge(t.centerCode(), "outline"),
                Ui.label(t.type().label() + "  ·  " + t.crewSize() + " crew  ·  " + t.missionsLast24h() + " missions/24h",
                        "text-muted", "text-small"));

        String missionText = switch (t.status()) {
            case EN_ROUTE -> "En route to " + t.activeIncidentCode();
            case ON_SCENE -> "On scene at " + t.activeIncidentCode();
            case RETURNING -> "Returning to base";
            case OUT_OF_SERVICE -> "Out of service";
            case AVAILABLE -> "Available at base";
        };
        HBox mission = Ui.row(8, Ui.icon(t.activeIncidentCode() == null ? MaterialDesignM.MAP_MARKER_OUTLINE
                : MaterialDesignA.ALERT_OUTLINE, 15, "#98a6bf"), Ui.label(missionText, "text-primary", "text-small"));

        HBox telemetry = Ui.row(10, Ui.linkIndicator(t.link(), t.lastHeartbeatAt()), Ui.spacer());
        link.ifPresent(l -> {
            if (l.batteryPercent() != null) {
                telemetry.getChildren().add(Ui.tip(Ui.row(4, Ui.icon(MaterialDesignB.BATTERY_70, 14, "#98a6bf"),
                        Ui.label(l.batteryPercent() + "%", "text-muted", "text-small")), "Battery (telemetry)"));
            }
            if (l.packetsMissed() > 0) {
                telemetry.getChildren().add(Ui.tip(Ui.row(4, Ui.icon(MaterialDesignW.WIFI_STRENGTH_2_ALERT, 14, "#f5c04a"),
                        Ui.label(Ui.number(l.lossRate() * 100, 0) + "% loss", "text-muted", "text-small")),
                        l.packetsMissed() + " heartbeat(s) lost out of " + (l.packetsReceived() + l.packetsMissed())));
            }
        });

        Button onMap = new Button(null, Ui.icon(MaterialDesignM.MAP_MARKER_RADIUS_OUTLINE, 15));
        onMap.getStyleClass().add("icon-button");
        onMap.setPadding(new Insets(5));
        Ui.tip(onMap, "Show on the live map");
        onMap.setOnAction(e -> ctx.shell().navigate("map", "team:" + t.code()));
        telemetry.getChildren().add(onMap);

        VBox card = new VBox(12, head, meta, mission, telemetry);
        boolean manageable = ctx.backend().isSupervisor() && t.centerCode().equals(ctx.backend().centerCode());
        if (manageable && t.status() == TeamStatus.OUT_OF_SERVICE) {
            Button back = Ui.button("Back in service", MaterialDesignC.CHECK, "btn-ghost");
            back.getStyleClass().add("btn-small");
            back.setOnAction(e -> setInService(t, true));
            card.getChildren().add(back);
        } else if (manageable && t.status().isDispatchable()) {
            Button off = Ui.button("Take out of service", MaterialDesignW.WRENCH_OUTLINE, "btn-ghost");
            off.getStyleClass().add("btn-small");
            off.setOnAction(e -> setInService(t, false));
            card.getChildren().add(off);
        }
        card.getStyleClass().add("team-card");
        if (t.link() == LinkStatus.LOST) {
            card.getStyleClass().add("lost");
        }
        if (t.code().equals(highlighted)) {
            card.setStyle("-fx-border-color: #4c8dff;");
        }
        return card;
    }

    private void setInService(TeamDto team, boolean inService) {
        Dialogs.confirm(ctx, (inService ? "Return " : "Take ") + team.code() + (inService ? " to service?" : " out of service?"),
                inService ? team.code() + " becomes available for dispatch again."
                        : team.code() + " will not be proposed by the decision engine until it is back in service.",
                inService ? "Back in service" : "Take out of service", !inService,
                () -> Async.run(() -> ctx.backend().teams().setInService(ctx.backend().token(), team.code(), inService,
                                inService ? "Back in service" : "Maintenance"),
                        updated -> ctx.shell().success(updated.code() + " is now " + updated.status().label().toLowerCase(Locale.ROOT)),
                        ctx.shell()::error));
    }

    private void registerTeam() {
        ComboBox<TeamType> type = new ComboBox<>(FXCollections.observableArrayList(TeamType.values()));
        type.setValue(TeamType.AMBULANCE);
        type.setConverter(Ui.converter(TeamType::label));
        type.setMaxWidth(Double.MAX_VALUE);
        TextField code = new TextField("AMB-06");
        type.valueProperty().addListener((o, a, b) -> code.setText(b.codePrefix() + "-"));
        TextField name = new TextField();
        name.setPromptText("e.g. Tunis Ambulance 3");
        Spinner<Integer> crew = new Spinner<>(1, 20, 2);
        crew.setMaxWidth(Double.MAX_VALUE);
        GeoPoint center = ctx.backend().session().center().location();
        TextField lat = new TextField(String.format(Locale.ROOT, "%.4f", center.latitude()));
        TextField lon = new TextField(String.format(Locale.ROOT, "%.4f", center.longitude()));
        Label error = Ui.label("", "form-error");
        error.setWrapText(true);

        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(10);
        form.addRow(0, labeled("Type", type), labeled("Code", code));
        form.add(labeled("Name", name), 0, 1, 2, 1);
        form.addRow(2, labeled("Crew size", crew), new VBox());
        form.addRow(3, labeled("Base latitude", lat), labeled("Base longitude", lon));
        form.add(error, 0, 4, 2, 1);

        Button cancel = Ui.ghost("Cancel", null);
        Button ok = Ui.primary("Register", MaterialDesignC.CHECK);
        VBox card = Dialogs.card("Register a rescue team", "The team joins " + ctx.backend().session().center().name()
                + "; the field simulator starts emitting its heartbeats.", form, 520, cancel, ok);
        cancel.setOnAction(e -> ctx.shell().closeDialog());
        ok.setOnAction(e -> {
            NewTeamRequest request;
            try {
                request = new NewTeamRequest(code.getText().strip().toUpperCase(Locale.ROOT), name.getText(), type.getValue(),
                        crew.getValue(), new GeoPoint(Double.parseDouble(lat.getText().strip()),
                        Double.parseDouble(lon.getText().strip())), ctx.backend().centerCode());
            } catch (RuntimeException ex) {
                error.setText("Check the coordinates (decimal degrees).");
                return;
            }
            Async.run(() -> ctx.backend().teams().create(ctx.backend().token(), request), created -> {
                ctx.shell().closeDialog();
                ctx.shell().success(created.code() + " registered");
            }, error::setText);
        });
        ctx.shell().showDialog(card);
    }

    private static VBox labeled(String label, Node input) {
        VBox box = new VBox(5, Ui.label(label, "form-label"), input);
        GridPane.setHgrow(box, Priority.ALWAYS);
        return box;
    }
}
