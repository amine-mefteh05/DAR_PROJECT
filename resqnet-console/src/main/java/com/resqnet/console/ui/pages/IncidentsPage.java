package com.resqnet.console.ui.pages;

import atlantafx.base.controls.CustomTextField;
import com.resqnet.common.dto.AssignmentDto;
import com.resqnet.common.dto.HistoryEntryDto;
import com.resqnet.common.dto.IncidentDetails;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.Severity;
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
import java.util.function.Predicate;
import javafx.collections.ListChangeListener;
import javafx.collections.MapChangeListener;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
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
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignA;
import org.kordamp.ikonli.materialdesign2.MaterialDesignC;
import org.kordamp.ikonli.materialdesign2.MaterialDesignM;

/** Incident management: filtered list by priority, details, timeline, status changes and notes. */
public final class IncidentsPage extends Page {

    private enum Scope {
        OPEN("Open", IncidentDto::isActive),
        AWAITING("Awaiting dispatch", i -> i.status() == IncidentStatus.REPORTED),
        IN_PROGRESS("In progress", i -> i.status() == IncidentStatus.DISPATCHED || i.status() == IncidentStatus.ON_SCENE),
        CLOSED("Closed", i -> !i.isActive());

        private final String label;
        private final Predicate<IncidentDto> test;

        Scope(String label, Predicate<IncidentDto> test) {
            this.label = label;
            this.test = test;
        }
    }

    private final TableView<IncidentDto> table = new TableView<>();
    private final VBox drawer = new VBox(16);
    private final ScrollPane drawerScroll = new ScrollPane(drawer);
    private final CustomTextField search = new CustomTextField();
    private final ToggleGroup scope = new ToggleGroup();
    private final Ui.Segment[] segments = new Ui.Segment[Scope.values().length];
    private final ComboBox<Object> severityFilter = new ComboBox<>();
    private final ComboBox<Object> categoryFilter = new ComboBox<>();
    private final CheckBox mineOnly = new CheckBox("My center only");
    private TableColumn<IncidentDto, IncidentDto> locationColumn;
    private TableColumn<IncidentDto, IncidentDto> centerColumn;
    private TableColumn<IncidentDto, IncidentDto> reportedColumn;
    private TableColumn<IncidentDto, IncidentDto> teamsColumn;
    private FilteredList<IncidentDto> filtered;
    private IncidentDetails details;
    private String selectedCode;

    public IncidentsPage(AppContext ctx) {
        super(ctx);
    }

    @Override
    public String id() {
        return "incidents";
    }

    @Override
    public String title() {
        return "Incidents";
    }

    @Override
    public String subtitle() {
        return "Every incident reported by the three centers, highest priority first";
    }

    @Override
    public Ikon icon() {
        return MaterialDesignA.ALERT_OUTLINE;
    }

    @Override
    protected Node build() {
        ConsoleState state = ctx.state();
        filtered = new FilteredList<>(state.incidents);
        table.setItems(new SortedList<>(filtered, Comparator
                .comparing((IncidentDto i) -> !i.isActive())
                .thenComparing(i -> i.isActive() ? rank(i.code()) : 0)
                .thenComparing(i -> -i.severity().level())
                .thenComparing(IncidentDto::reportedAt, Comparator.reverseOrder())));
        configureTable();

        for (Scope s : Scope.values()) {
            segments[s.ordinal()] = new Ui.Segment(s.label, scope, s);
        }
        segments[0].setSelected(true);
        Ui.keepSelection(scope);
        scope.selectedToggleProperty().addListener((o, a, b) -> applyFilter());

        search.setPromptText("Search code, title, address");
        search.setLeft(Ui.icon(MaterialDesignM.MAGNIFY, 16, "icon-muted"));
        search.setPrefWidth(240);
        search.setMinWidth(160);
        search.textProperty().addListener((o, a, b) -> applyFilter());
        severityFilter.getItems().add("All severities");
        severityFilter.getItems().addAll((Object[]) new Severity[] {Severity.CRITICAL, Severity.HIGH, Severity.MODERATE,
                Severity.LOW});
        severityFilter.getSelectionModel().selectFirst();
        severityFilter.setConverter(Ui.converter(o -> o instanceof Severity s ? s.label() : String.valueOf(o)));
        severityFilter.valueProperty().addListener((o, a, b) -> applyFilter());
        categoryFilter.getItems().add("All categories");
        categoryFilter.getItems().addAll((Object[]) IncidentCategory.values());
        categoryFilter.getSelectionModel().selectFirst();
        categoryFilter.setConverter(Ui.converter(o -> o instanceof IncidentCategory c ? c.label() : String.valueOf(o)));
        categoryFilter.valueProperty().addListener((o, a, b) -> applyFilter());
        severityFilter.setMinWidth(Region.USE_PREF_SIZE);
        categoryFilter.setMinWidth(Region.USE_PREF_SIZE);
        mineOnly.selectedProperty().addListener((o, a, b) -> applyFilter());
        mineOnly.setMinWidth(Region.USE_PREF_SIZE);
        FlowPane toolbar = new FlowPane(10, 10, Ui.segmented(segments), search, severityFilter, categoryFilter, mineOnly);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        table.setPlaceholder(Ui.empty(MaterialDesignC.CHECK_CIRCLE_OUTLINE, "No incident in this view",
                "Change the filters or the search, or report a new incident."));
        VBox tablePanel = Ui.panel(null, null, null, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        VBox left = new VBox(16, toolbar, tablePanel);
        VBox.setVgrow(tablePanel, Priority.ALWAYS);
        HBox.setHgrow(left, Priority.ALWAYS);
        left.setMinWidth(420);

        drawerScroll.setFitToWidth(true);
        drawerScroll.getStyleClass().add("panel");
        drawerScroll.setPrefWidth(400);
        drawerScroll.setMinWidth(340);
        drawerScroll.setMaxWidth(440);
        drawer.getStyleClass().add("panel-body");
        drawer.setPadding(new Insets(16, 18, 18, 18));
        showDrawer(false);

        HBox content = new HBox(20, left, drawerScroll);
        content.getStyleClass().add("page");

        table.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> {
            if (b != null && !b.code().equals(selectedCode)) {
                open(b.code());
            }
        });
        state.incidents.addListener((ListChangeListener<IncidentDto>) c -> {
            table.refresh();
            updateCounts();
            if (selectedCode != null) {
                state.incident(selectedCode).filter(i -> details == null || i.version() != details.incident().version())
                        .ifPresent(i -> load(selectedCode));
            }
        });
        state.priorities.addListener((MapChangeListener<String, IncidentPriorityDto>) c -> table.refresh());
        applyFilter();
        return content;
    }

    @Override
    public void onShow(Object argument) {
        if (argument instanceof String code && code.startsWith("INC")) {
            ctx.state().incident(code).ifPresent(i -> {
                Scope target = i.isActive() ? Scope.OPEN : Scope.CLOSED;
                segments[target.ordinal()].setSelected(true);
            });
            open(code);
            table.getItems().stream().filter(i -> i.code().equals(code)).findFirst().ifPresent(i -> {
                table.getSelectionModel().select(i);
                table.scrollTo(i);
            });
        }
    }

    private int rank(String code) {
        IncidentPriorityDto p = ctx.state().priorities.get(code);
        return p == null ? 999 : p.rank();
    }

    private void applyFilter() {
        String text = search.getText() == null ? "" : search.getText().strip().toLowerCase(Locale.ROOT);
        Scope sc = scope.getSelectedToggle() == null ? Scope.OPEN : (Scope) scope.getSelectedToggle().getUserData();
        Object sev = severityFilter.getValue();
        Object cat = categoryFilter.getValue();
        String me = ctx.backend().centerCode();
        filtered.setPredicate(i -> sc.test.test(i)
                && (!(sev instanceof Severity s) || i.severity() == s)
                && (!(cat instanceof IncidentCategory c) || i.category() == c)
                && (!mineOnly.isSelected() || i.centerCode().equals(me))
                && (text.isEmpty() || (i.code() + " " + i.title() + " " + i.address() + " " + i.centerCode())
                .toLowerCase(Locale.ROOT).contains(text)));
        updateCounts();
    }

    private void updateCounts() {
        List<IncidentDto> all = ctx.state().incidents;
        for (Scope s : Scope.values()) {
            segments[s.ordinal()].setCount(all.stream().filter(s.test).count());
        }
    }

    // ------------------------------------------------------------------ table

    private void configureTable() {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<IncidentDto, IncidentDto> severity = Ui.column("Severity", 118, i -> Ui.severity(i.severity()));
        severity.setMinWidth(118);
        table.getColumns().add(severity);
        table.getColumns().add(Ui.column("Incident", 300, i -> {
            Label title = Ui.label(i.title(), "text-strong");
            title.setMinWidth(0);
            return Ui.col(3, title, Ui.row(8, Ui.code(i.code(), "text-xsmall"),
                    Ui.label(i.category().label(), "text-muted", "text-small")));
        }));
        locationColumn = Ui.column("Location", 200, i -> {
            Label place = Ui.label(Ui.place(i), "text-secondary", "text-small");
            place.setMinWidth(0);
            return place;
        });
        table.getColumns().add(locationColumn);
        TableColumn<IncidentDto, IncidentDto> status = Ui.column("Status", 150, i -> Ui.incidentStatus(i.status()));
        status.setMinWidth(150);
        table.getColumns().add(status);
        teamsColumn = Ui.column("Teams", 130, i -> !i.engagedTeams().isEmpty()
                ? Ui.label(String.join(", ", i.engagedTeams()), "code-text", "text-xsmall")
                : Ui.label(i.isActive() ? "None assigned" : "–", i.isActive() ? "text-attention" : "text-muted", "text-small"));
        table.getColumns().add(teamsColumn);
        TableColumn<IncidentDto, IncidentDto> priority = Ui.column("Priority", 78, i -> {
            IncidentPriorityDto p = ctx.state().priorities.get(i.code());
            return Ui.label(p == null || !i.isActive() ? "–" : "#" + p.rank(), "code-text");
        });
        priority.setMinWidth(78);
        table.getColumns().add(priority);
        reportedColumn = Ui.column("Reported", 110, i -> Ui.col(1, Ui.label(Ui.ago(i.reportedAt()), "text-small"),
                Ui.label(Ui.dateTime(i.reportedAt()), "code-text", "text-xsmall")));
        table.getColumns().add(reportedColumn);
        centerColumn = Ui.column("Center", 72, i -> Ui.tag(i.centerCode(), "code"));
        table.getColumns().add(centerColumn);
    }

    /** The details pane takes room from the table: secondary columns step aside while it is open. */
    private void showDrawer(boolean visible) {
        drawerScroll.setVisible(visible);
        drawerScroll.setManaged(visible);
        if (locationColumn != null) {
            locationColumn.setVisible(!visible);
            centerColumn.setVisible(!visible);
            reportedColumn.setVisible(!visible);
            teamsColumn.setVisible(!visible);
        }
    }

    // ------------------------------------------------------------------ details pane

    private void open(String code) {
        selectedCode = code;
        showDrawer(true);
        load(code);
    }

    private void close() {
        selectedCode = null;
        details = null;
        showDrawer(false);
        table.getSelectionModel().clearSelection();
    }

    private void load(String code) {
        Async.run(() -> ctx.backend().incidents().details(ctx.backend().token(), code), d -> {
            if (code.equals(selectedCode)) {
                details = d;
                renderDrawer();
            }
        }, ctx.shell()::error);
    }

    private void renderDrawer() {
        IncidentDto i = details.incident();
        boolean mine = i.centerCode().equals(ctx.backend().centerCode());
        Button close = Ui.iconButton(MaterialDesignC.CLOSE, "Close the details");
        close.setOnAction(e -> close());

        HBox top = Ui.row(8, Ui.icon(Icons.category(i.category()), 16, "icon-muted"), Ui.code(i.code()),
                Ui.tag(i.centerCode(), "code"), Ui.spacer(), close);
        VBox.setMargin(top, new Insets(-6, -8, 0, 0));
        VBox header = Ui.col(8, top, Ui.wrapped(i.title(), "text-large"),
                Ui.row(16, Ui.severity(i.severity()), Ui.incidentStatus(i.status())));

        Button allocate = Ui.primary("Allocate teams", MaterialDesignA.ARROW_RIGHT);
        allocate.setOnAction(e -> ctx.shell().navigate("allocation", i.code()));
        MenuButton status = new MenuButton("Update status");
        status.getStyleClass().addAll("btn", "secondary");
        for (IncidentStatus target : i.status().manualTransitions()) {
            MenuItem item = new MenuItem(Ui.incidentStatusText(target));
            item.setOnAction(e -> changeStatus(i, target));
            status.getItems().add(item);
        }
        status.setMinWidth(Region.USE_PREF_SIZE);
        Button note = Ui.secondary("Add note", null);
        note.setOnAction(e -> addNote(i));
        Button onMap = Ui.iconButton(MaterialDesignM.MAP_MARKER_OUTLINE, "Show on the map");
        onMap.setOnAction(e -> ctx.shell().navigate("map", "incident:" + i.code()));
        FlowPane actions = new FlowPane(8, 8);
        if (mine && i.isActive()) {
            actions.getChildren().add(allocate);
        }
        if (mine && !status.getItems().isEmpty()) {
            actions.getChildren().add(status);
        }
        actions.getChildren().addAll(note, onMap);

        drawer.getChildren().setAll(header, actions);
        if (!mine) {
            drawer.getChildren().add(Ui.notice(Ui.Tone.NEUTRAL, MaterialDesignA.ACCOUNT_LOCK_OUTLINE, null,
                    "Handled by center " + i.centerCode() + ". You can follow it and add notes; its owner assigns "
                            + "the teams and updates the status."));
        }

        IncidentPriorityDto p = ctx.state().priorities.get(i.code());
        GridPane facts = Ui.facts(104);
        Ui.fact(facts, "Location", Ui.place(i));
        Ui.fact(facts, "Coordinates", Ui.code(String.format(Locale.ROOT, "%.4f, %.4f", i.location().latitude(),
                i.location().longitude())));
        Ui.fact(facts, "Casualties", i.estimatedVictims() + " estimated");
        Ui.fact(facts, "Reported", Ui.dateTime(i.reportedAt()) + " by " + i.reportedBy());
        if (i.isActive()) {
            Ui.fact(facts, "Elapsed", Ui.elapsed(i.reportedAt()));
        }
        if (p != null && i.isActive()) {
            Ui.fact(facts, "Priority", "#" + p.rank() + " of open incidents. " + p.rationale());
        }
        drawer.getChildren().addAll(Ui.rule(), facts);

        if (i.description() != null && !i.description().isBlank()) {
            drawer.getChildren().addAll(Ui.overline("Caller report"), Ui.wrapped(i.description(), "text-secondary"));
        }

        drawer.getChildren().addAll(Ui.rule(), Ui.overline("Assigned teams (" + details.assignments().size() + ")"));
        if (details.assignments().isEmpty()) {
            drawer.getChildren().add(Ui.label("No team has been dispatched yet.", "text-muted", "text-small"));
        }
        for (AssignmentDto a : details.assignments()) {
            drawer.getChildren().add(assignmentRow(a, mine));
        }
        drawer.getChildren().addAll(Ui.rule(), Ui.overline("Timeline"), timeline());
    }

    private HBox assignmentRow(AssignmentDto a, boolean mine) {
        String eta = a.etaMinutes() == null ? "" : " · ETA " + Ui.number(a.etaMinutes(), 0) + " min";
        String origin = a.engineScore() == null ? "manual dispatch" : "recommended (" + Ui.number(a.engineScore(), 0) + "/100)";
        VBox text = Ui.col(3,
                Ui.row(8, Ui.code(a.teamCode()), Ui.label(a.teamType() == null ? "" : a.teamType().label(), "text-muted",
                        "text-small"), a.mutualAid() ? Ui.tag("Mutual aid") : new Region()),
                Ui.row(10, a.status().isActive() ? Ui.status(Ui.Tone.ACTIVE, a.status().label())
                        : Ui.status(Ui.Tone.NEUTRAL, a.status().label()), Ui.label(Ui.time(a.assignedAt()) + eta,
                        "text-muted", "text-small")),
                Ui.label("Dispatched by " + a.assignedBy() + ", " + origin, "text-muted", "text-xsmall"));
        HBox row = Ui.row(10, Ui.icon(a.teamType() == null ? MaterialDesignA.ACCOUNT_GROUP_OUTLINE
                : Icons.teamType(a.teamType()), 16, "icon-muted"), Ui.grow(text));
        row.setAlignment(Pos.TOP_LEFT);
        if (a.status().isActive() && mine) {
            Button recall = Ui.small(Ui.danger("Recall", null));
            recall.setOnAction(e -> Dialogs.confirm(ctx, "Recall " + a.teamCode() + "?",
                    "The assignment is cancelled and " + a.teamCode() + " is ordered back to its base. The incident returns "
                            + "to the dispatch queue if no other team is assigned.",
                    "Recall team", true, () -> Async.run(
                            () -> ctx.backend().allocation().cancel(ctx.backend().token(), a.id(), "Recalled from console"),
                            done -> ctx.shell().success(a.teamCode() + " recalled"), ctx.shell()::error)));
            row.getChildren().add(recall);
        }
        return row;
    }

    private VBox timeline() {
        VBox box = new VBox(0);
        var history = details.history();
        for (int k = history.size() - 1; k >= 0; k--) {
            HistoryEntryDto h = history.get(k);
            Region dot = new Region();
            dot.getStyleClass().add("timeline-dot");
            Region line = new Region();
            line.getStyleClass().add("timeline-line");
            VBox.setVgrow(line, Priority.ALWAYS);
            VBox rail = new VBox(dot, line);
            rail.setAlignment(Pos.TOP_CENTER);
            rail.setMinWidth(9);
            VBox.setMargin(dot, new Insets(4, 0, 0, 0));
            VBox text = Ui.col(2, Ui.label(humanAction(h), "text-strong", "text-small"));
            if (h.details() != null && !h.details().isBlank()) {
                text.getChildren().add(Ui.wrapped(h.details(), "text-secondary", "text-small"));
            }
            text.getChildren().add(Ui.label(h.actor(), "text-muted", "text-xsmall"));
            text.setPadding(new Insets(0, 0, 12, 0));
            HBox item = new HBox(10, Ui.label(Ui.timeSeconds(h.at()), "timeline-time"), rail, Ui.grow(text));
            item.setAlignment(Pos.TOP_LEFT);
            item.getStyleClass().add("timeline-item");
            box.getChildren().add(item);
        }
        return box;
    }

    private static String humanAction(HistoryEntryDto h) {
        return switch (h.action()) {
            case "STATUS_CHANGED" -> (h.fromStatus() == null ? "" : Ui.incidentStatusText(h.fromStatus()) + " → ")
                    + (h.toStatus() == null ? "" : Ui.incidentStatusText(h.toStatus()));
            case "TEAM_DISPATCHED" -> "Team dispatched";
            case "TEAM_ON_SCENE" -> "Team on scene";
            case "TEAM_RELEASED" -> "Team released";
            case "TEAM_RECALLED" -> "Team recalled";
            case "ORDER_ACKNOWLEDGED" -> "Order acknowledged by the unit";
            case "MUTUAL_AID_REQUESTED" -> "Mutual aid requested";
            case "NOTE" -> "Note";
            case "REPORTED" -> "Incident reported";
            default -> h.action().replace('_', ' ').toLowerCase(Locale.ROOT);
        };
    }

    private void changeStatus(IncidentDto incident, IncidentStatus target) {
        TextArea note = new TextArea();
        note.setPromptText("Note for the timeline (optional)");
        note.setPrefRowCount(3);
        note.setWrapText(true);
        boolean releases = target == IncidentStatus.RESOLVED || target == IncidentStatus.CANCELLED;
        Button cancel = Ui.secondary("Cancel", null);
        Button ok = target == IncidentStatus.CANCELLED ? Ui.dangerPrimary("Cancel incident", null)
                : Ui.primary("Mark as " + Ui.incidentStatusText(target).toLowerCase(Locale.ROOT), null);
        Label effect = Ui.wrapped(releases && !incident.engagedTeams().isEmpty()
                ? "Assigned teams (" + String.join(", ", incident.engagedTeams()) + ") are released and return to base."
                : "The change is recorded in the timeline and shared with every center.", "dialog-text");
        VBox card = Dialogs.card(incident.code() + ": " + Ui.incidentStatusText(incident.status()) + " → "
                + Ui.incidentStatusText(target), null, Ui.col(10, effect, note), 480, cancel, ok);
        cancel.setOnAction(e -> ctx.shell().closeDialog());
        ok.setOnAction(e -> {
            ok.setDisable(true);
            Async.run(() -> ctx.backend().incidents().changeStatus(ctx.backend().token(), incident.code(), target,
                            note.getText()),
                    updated -> {
                        ctx.shell().closeDialog();
                        ctx.shell().success(updated.code() + " is now " + Ui.incidentStatusText(updated.status())
                                .toLowerCase(Locale.ROOT));
                    }, message -> {
                        ok.setDisable(false);
                        ctx.shell().error(message);
                    });
        });
        ctx.shell().showDialog(card);
    }

    private void addNote(IncidentDto incident) {
        TextArea note = new TextArea();
        note.setPromptText("Information from the field, caller update...");
        note.setPrefRowCount(4);
        note.setWrapText(true);
        Label error = Ui.wrapped("", "form-error");
        Button cancel = Ui.secondary("Cancel", null);
        Button ok = Ui.primary("Add to timeline", null);
        VBox card = Dialogs.card("Add a note to " + incident.code(), "Notes are visible to every center.",
                Ui.col(8, note, error), 480, cancel, ok);
        cancel.setOnAction(e -> ctx.shell().closeDialog());
        ok.setOnAction(e -> {
            if (note.getText() == null || note.getText().isBlank()) {
                error.setText("Write the note first.");
                return;
            }
            Async.run(() -> ctx.backend().incidents().addNote(ctx.backend().token(), incident.code(), note.getText()),
                    updated -> {
                        ctx.shell().closeDialog();
                        ctx.shell().success("Note added to " + incident.code());
                        load(incident.code());
                    }, error::setText);
        });
        ctx.shell().showDialog(card);
    }
}
