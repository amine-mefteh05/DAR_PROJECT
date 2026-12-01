package com.resqnet.console.ui.pages;

import atlantafx.base.controls.CustomTextField;
import atlantafx.base.theme.Styles;
import com.resqnet.common.dto.AgentLinkDto;
import com.resqnet.common.dto.IncidentDto;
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
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignA;
import org.kordamp.ikonli.materialdesign2.MaterialDesignD;
import org.kordamp.ikonli.materialdesign2.MaterialDesignM;
import org.kordamp.ikonli.materialdesign2.MaterialDesignP;

/** Rescue teams: who can be dispatched, who is committed, who is unavailable and who needs attention. */
public final class TeamsPage extends Page {

    /** Exclusive groups, in reading order: anything needing attention comes first. */
    private enum Group {
        ATTENTION("Needs attention", "Radio signal lost: the unit cannot be reached or dispatched"),
        AVAILABLE("Available", "Can be dispatched now (teams returning to base can be redirected)"),
        COMMITTED("Committed", "En route to or working on an incident"),
        UNAVAILABLE("Unavailable", "Out of service");

        private final String label;
        private final String description;

        Group(String label, String description) {
            this.label = label;
            this.description = description;
        }

        static Group of(TeamDto t) {
            if (t.link() != LinkStatus.ONLINE && t.status() != TeamStatus.OUT_OF_SERVICE) {
                return ATTENTION;
            }
            if (t.status() == TeamStatus.OUT_OF_SERVICE) {
                return UNAVAILABLE;
            }
            if (t.status() == TeamStatus.EN_ROUTE || t.status() == TeamStatus.ON_SCENE) {
                return COMMITTED;
            }
            return AVAILABLE;
        }
    }

    private static final double W_TEAM = 240;
    private static final double W_CENTER = 52;
    private static final double W_STATUS = 140;
    private static final double W_RADIO = 150;
    private static final double W_BATTERY = 56;
    private static final double W_ACTIONS = 64;

    private final VBox list = new VBox();
    private final CustomTextField search = new CustomTextField();
    private final ToggleGroup filter = new ToggleGroup();
    private final Ui.Segment all;
    private final Ui.Segment[] segments = new Ui.Segment[Group.values().length];
    private final CheckBox mineOnly = new CheckBox("My center only");
    private String signature = "";
    private String highlighted;

    public TeamsPage(AppContext ctx) {
        super(ctx);
        all = new Ui.Segment("All", filter, null);
        for (Group g : Group.values()) {
            segments[g.ordinal()] = new Ui.Segment(g.label, filter, g);
        }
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
        return "Availability and status of every team of the three centers";
    }

    @Override
    public Ikon icon() {
        return MaterialDesignA.ACCOUNT_GROUP_OUTLINE;
    }

    @Override
    protected Node build() {
        ConsoleState state = ctx.state();
        all.setSelected(true);
        Ui.keepSelection(filter);
        filter.selectedToggleProperty().addListener((o, a, b) -> render(true));
        Ui.Segment[] options = new Ui.Segment[segments.length + 1];
        options[0] = all;
        System.arraycopy(segments, 0, options, 1, segments.length);

        search.setPromptText("Search code, name, type");
        search.setLeft(Ui.icon(MaterialDesignM.MAGNIFY, 16, "icon-muted"));
        search.setPrefWidth(220);
        search.textProperty().addListener((o, a, b) -> render(true));
        mineOnly.selectedProperty().addListener((o, a, b) -> render(true));
        mineOnly.setMinWidth(Region.USE_PREF_SIZE);
        HBox filters = Ui.row(10, search, mineOnly);
        FlowPane toolbar = new FlowPane(16, 10, Ui.segmented(options), filters);
        HBox top = Ui.row(16, Ui.grow(toolbar));
        if (ctx.backend().isSupervisor()) {
            Button register = Ui.secondary("Register team", MaterialDesignP.PLUS);
            register.setOnAction(e -> registerTeam());
            top.getChildren().add(register);
        }

        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        VBox panel = Ui.panel(null, null, null, scroll);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        VBox page = new VBox(16, top, panel);
        VBox.setVgrow(panel, Priority.ALWAYS);
        page.getStyleClass().add("page");

        state.teams.addListener((ListChangeListener<TeamDto>) c -> render(false));
        state.links.addListener((ListChangeListener<AgentLinkDto>) c -> render(false));
        state.incidents.addListener((ListChangeListener<IncidentDto>) c -> render(false));
        Timeline ages = new Timeline(new KeyFrame(Duration.seconds(5), e -> render(true)));
        ages.setCycleCount(Timeline.INDEFINITE);
        ages.play();
        render(true);
        return page;
    }

    @Override
    public void onShow(Object argument) {
        if (argument instanceof String code) {
            highlighted = code;
            all.setSelected(true);
            render(true);
        }
    }

    // ------------------------------------------------------------------ list

    /** Rebuilds the rows when something visible changed (position updates alone do not trigger a rebuild). */
    private void render(boolean force) {
        ConsoleState state = ctx.state();
        String sig = state.teams.stream().map(t -> t.code() + t.status() + t.link() + t.activeIncidentCode())
                .collect(Collectors.joining("|"));
        if (!force && sig.equals(signature)) {
            return;
        }
        signature = sig;
        all.setCount(state.teams.size());
        for (Group g : Group.values()) {
            segments[g.ordinal()].setCount(state.teams.stream().filter(t -> Group.of(t) == g).count());
        }
        String text = search.getText() == null ? "" : search.getText().toLowerCase(Locale.ROOT);
        Group only = filter.getSelectedToggle() == null ? null : (Group) filter.getSelectedToggle().getUserData();
        String me = ctx.backend().centerCode();
        List<TeamDto> visible = state.teams.stream()
                .filter(t -> !mineOnly.isSelected() || t.centerCode().equals(me))
                .filter(t -> text.isEmpty() || (t.code() + " " + t.name() + " " + t.type().label() + " " + t.centerCode())
                        .toLowerCase(Locale.ROOT).contains(text))
                .sorted(Comparator.comparing(TeamDto::code))
                .toList();

        list.getChildren().setAll(header());
        boolean any = false;
        for (Group g : Group.values()) {
            if (only != null && only != g) {
                continue;
            }
            List<TeamDto> members = visible.stream().filter(t -> Group.of(t) == g).toList();
            if (members.isEmpty()) {
                continue;
            }
            any = true;
            HBox groupHeader = Ui.row(8, Ui.overline(g.label), Ui.label(String.valueOf(members.size()), "code-text",
                    "text-xsmall"), Ui.label(g.description, "text-muted", "text-xsmall"));
            groupHeader.getStyleClass().add("group-header");
            if (g == Group.ATTENTION) {
                groupHeader.getChildren().set(0, Ui.label(g.label.toUpperCase(Locale.ENGLISH), "overline", "text-critical"));
            }
            list.getChildren().add(groupHeader);
            members.forEach(t -> list.getChildren().add(row(t)));
        }
        if (!any) {
            list.getChildren().add(Ui.empty(MaterialDesignA.ACCOUNT_SEARCH_OUTLINE, "No team in this view",
                    "Change the filter or the search."));
        }
    }

    private HBox header() {
        HBox header = new HBox(12, Ui.width(Ui.overline("Team"), W_TEAM), Ui.width(Ui.overline("Center"), W_CENTER),
                Ui.width(Ui.overline("Status"), W_STATUS), Ui.grow(Ui.overline("Assignment")),
                Ui.width(Ui.overline("Radio"), W_RADIO), Ui.width(Ui.overline("Battery"), W_BATTERY),
                Ui.width(new Region(), W_ACTIONS));
        header.getStyleClass().add("list-header");
        return header;
    }

    private HBox row(TeamDto t) {
        Optional<AgentLinkDto> link = ctx.state().link(t.code());
        Label name = Ui.label(t.name(), "text-small");
        name.setMinWidth(0);
        HBox team = Ui.width(Ui.row(10, Ui.icon(Icons.teamType(t.type()), 17, "icon-muted"),
                Ui.col(2, Ui.row(8, Ui.code(t.code(), "text-strong"), Ui.label(t.type().label(), "text-muted", "text-xsmall")),
                        name)), W_TEAM);

        Node assignment;
        if (t.activeIncidentCode() != null) {
            String title = ctx.state().incident(t.activeIncidentCode()).map(IncidentDto::title).orElse("");
            Label incidentTitle = Ui.label(title, "text-secondary", "text-small");
            incidentTitle.setMinWidth(0);
            HBox box = Ui.row(8, Ui.code(t.activeIncidentCode(), "text-xsmall"), incidentTitle);
            box.setMinWidth(0);
            assignment = box;
        } else {
            assignment = Ui.label(t.status() == TeamStatus.AVAILABLE ? "At base" : "–", "text-muted", "text-small");
        }
        Region assignmentBox = Ui.grow(cell(assignment));
        assignmentBox.setMinWidth(80);

        Label battery = Ui.label(link.map(l -> l.batteryPercent() == null ? "–" : l.batteryPercent() + "%").orElse("–"),
                "mono", "text-small");
        link.filter(l -> l.batteryPercent() != null && l.batteryPercent() < 25).ifPresent(l -> {
            battery.getStyleClass().addAll("text-attention", "text-strong");
            Ui.tip(battery, "Low battery");
        });
        HBox radio = Ui.width(cell(Ui.linkStatus(t.link(), t.lastHeartbeatAt())), W_RADIO);
        link.filter(l -> l.packetsMissed() > 0).ifPresent(l -> Ui.tip(radio, l.packetsMissed()
                + " heartbeat(s) missed out of " + (l.packetsReceived() + l.packetsMissed()) + " ("
                + Ui.number(l.lossRate() * 100, 1) + "% loss)"));

        HBox content = new HBox(12, team, Ui.width(cell(Ui.tag(t.centerCode(), "code")), W_CENTER),
                Ui.width(cell(Ui.teamStatus(t.status())), W_STATUS), assignmentBox, radio,
                Ui.width(cell(battery), W_BATTERY), Ui.width(actions(t), W_ACTIONS));
        content.getStyleClass().add("row-content");
        content.setPadding(new Insets(10, 16, 10, 16));
        HBox row = new HBox(Ui.grow(content));
        row.getStyleClass().addAll("list-row", "flush");
        if (t.code().equals(highlighted)) {
            row.getStyleClass().add("selected");
        }
        return row;
    }

    /** Table cell content, vertically centred like every other cell of the row. */
    private static HBox cell(Node content) {
        HBox box = new HBox(content);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private HBox actions(TeamDto t) {
        Button onMap = Ui.iconButton(MaterialDesignM.MAP_MARKER_OUTLINE, "Show on the map");
        onMap.setOnAction(e -> ctx.shell().navigate("map", "team:" + t.code()));
        HBox box = Ui.row(2, onMap);
        box.setAlignment(Pos.CENTER_RIGHT);
        boolean manageable = ctx.backend().isSupervisor() && t.centerCode().equals(ctx.backend().centerCode());
        if (manageable && (t.status() == TeamStatus.OUT_OF_SERVICE || t.status().isDispatchable())) {
            MenuButton more = new MenuButton(null, Ui.icon(MaterialDesignD.DOTS_VERTICAL, 17));
            more.getStyleClass().add("icon-btn");
            Ui.tip(more, "Fleet management");
            MenuItem item = t.status() == TeamStatus.OUT_OF_SERVICE ? new MenuItem("Return to service")
                    : new MenuItem("Take out of service");
            item.setOnAction(e -> setInService(t, t.status() == TeamStatus.OUT_OF_SERVICE));
            more.getItems().add(item);
            box.getChildren().add(more);
        }
        return box;
    }

    // ------------------------------------------------------------------ fleet management (supervisors)

    private void setInService(TeamDto team, boolean inService) {
        Dialogs.confirm(ctx, (inService ? "Return " + team.code() + " to service?" : "Take " + team.code() + " out of service?"),
                inService ? team.code() + " becomes available for dispatch again."
                        : team.code() + " will not be proposed for any incident until it returns to service.",
                inService ? "Return to service" : "Take out of service", !inService,
                () -> Async.run(() -> ctx.backend().teams().setInService(ctx.backend().token(), team.code(), inService,
                                inService ? "Back in service" : "Maintenance"),
                        updated -> ctx.shell().success(updated.code() + " is now "
                                + Ui.teamStatusText(updated.status()).toLowerCase(Locale.ROOT)),
                        ctx.shell()::error));
    }

    private void registerTeam() {
        ComboBox<TeamType> type = new ComboBox<>(FXCollections.observableArrayList(TeamType.values()));
        type.setValue(TeamType.AMBULANCE);
        type.setConverter(Ui.converter(TeamType::label));
        type.setMaxWidth(Double.MAX_VALUE);
        TextField code = new TextField(TeamType.AMBULANCE.codePrefix() + "-");
        type.valueProperty().addListener((o, a, b) -> code.setText(b.codePrefix() + "-"));
        TextField name = new TextField();
        name.setPromptText("e.g. Tunis Ambulance 3");
        Spinner<Integer> crew = new Spinner<>(1, 20, 2);
        crew.setMaxWidth(Double.MAX_VALUE);
        GeoPoint center = ctx.backend().session().center().location();
        TextField lat = new TextField(String.format(Locale.ROOT, "%.4f", center.latitude()));
        TextField lon = new TextField(String.format(Locale.ROOT, "%.4f", center.longitude()));
        Label error = Ui.wrapped("", "form-error");

        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        ColumnConstraints half = new ColumnConstraints();
        half.setPercentWidth(50);
        form.getColumnConstraints().addAll(half, half);
        form.addRow(0, labeled("Type", type), labeled("Code", code));
        form.add(labeled("Name", name), 0, 1, 2, 1);
        form.addRow(2, labeled("Crew size", crew), new VBox());
        form.addRow(3, labeled("Base latitude", lat), labeled("Base longitude", lon));
        form.add(error, 0, 4, 2, 1);

        Button cancel = Ui.secondary("Cancel", null);
        Button ok = Ui.primary("Register team", null);
        VBox card = Dialogs.card("Register a rescue team", "The team joins " + ctx.backend().session().center().name()
                + " and is available as soon as its unit reports in.", form, 520, cancel, ok);
        cancel.setOnAction(e -> ctx.shell().closeDialog());
        ok.setOnAction(e -> {
            error.setText("");
            lat.pseudoClassStateChanged(Styles.STATE_DANGER, false);
            lon.pseudoClassStateChanged(Styles.STATE_DANGER, false);
            NewTeamRequest request;
            try {
                request = new NewTeamRequest(code.getText().strip().toUpperCase(Locale.ROOT), name.getText(), type.getValue(),
                        crew.getValue(), new GeoPoint(Double.parseDouble(lat.getText().strip()),
                        Double.parseDouble(lon.getText().strip())), ctx.backend().centerCode());
            } catch (RuntimeException ex) {
                lat.pseudoClassStateChanged(Styles.STATE_DANGER, true);
                lon.pseudoClassStateChanged(Styles.STATE_DANGER, true);
                error.setText("Check the base coordinates (decimal degrees, e.g. 36.8065).");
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
        if (input instanceof Region region) {
            region.setMaxWidth(Double.MAX_VALUE);
        }
        return box;
    }
}
