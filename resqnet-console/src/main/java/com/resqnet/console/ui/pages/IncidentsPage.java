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
import java.util.Locale;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.ListChangeListener;
import javafx.collections.MapChangeListener;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignA;
import org.kordamp.ikonli.materialdesign2.MaterialDesignC;
import org.kordamp.ikonli.materialdesign2.MaterialDesignF;
import org.kordamp.ikonli.materialdesign2.MaterialDesignM;
import org.kordamp.ikonli.materialdesign2.MaterialDesignN;

/** Incident management: searchable list, details, history, status changes and notes. */
public final class IncidentsPage extends Page {

    private final TableView<IncidentDto> table = new TableView<>();
    private final VBox drawer = new VBox(14);
    private final ScrollPane drawerScroll = new ScrollPane(drawer);
    private final CustomTextField search = new CustomTextField();
    private final ToggleGroup scope = new ToggleGroup();
    private final ComboBox<Object> severityFilter = new ComboBox<>();
    private final ComboBox<Object> categoryFilter = new ComboBox<>();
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
        return "Every emergency reported by the coordination centers";
    }

    @Override
    public Ikon icon() {
        return MaterialDesignA.ALERT_OUTLINE;
    }

    @Override
    protected Node build() {
        ConsoleState state = ctx.state();
        filtered = new FilteredList<>(state.incidents);
        SortedList<IncidentDto> sorted = new SortedList<>(filtered, Comparator
                .comparing((IncidentDto i) -> !i.isActive())
                .thenComparing(i -> rank(i.code()))
                .thenComparing(i -> -i.severity().level())
                .thenComparing(IncidentDto::reportedAt, Comparator.reverseOrder()));
        table.setItems(sorted);
        configureTable();

        search.setPromptText("Search code, title, address...");
        search.setLeft(Ui.icon(MaterialDesignM.MAGNIFY, 16));
        search.setPrefWidth(250);
        search.setMinWidth(160);
        search.textProperty().addListener((o, a, b) -> applyFilter());
        HBox chips = new HBox(6);
        for (String s : new String[] {"Active", "Resolved", "All"}) {
            ToggleButton chip = Ui.chip(s, scope);
            chips.getChildren().add(chip);
            chip.setSelected(s.equals("Active"));
        }
        Ui.fixed(chips);
        scope.selectedToggleProperty().addListener((o, a, b) -> {
            if (b == null) {
                a.setSelected(true);
            }
            applyFilter();
        });
        severityFilter.getItems().add("All severities");
        severityFilter.getItems().addAll((Object[]) Severity.values());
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
        HBox toolbar = Ui.row(10, search, chips, severityFilter, categoryFilter);

        table.setPlaceholder(Ui.emptyState(MaterialDesignC.CHECK_CIRCLE_OUTLINE, "No incident matches",
                "Adjust the search or the filters, or report a new emergency."));
        VBox tableCard = new VBox(table);
        tableCard.getStyleClass().add("card-flat");
        tableCard.setPadding(new javafx.geometry.Insets(4, 8, 8, 8));
        VBox.setVgrow(table, Priority.ALWAYS);
        VBox left = new VBox(14, toolbar, tableCard);
        VBox.setVgrow(tableCard, Priority.ALWAYS);
        HBox.setHgrow(left, Priority.ALWAYS);

        drawer.getStyleClass().add("card");
        drawerScroll.setFitToWidth(true);
        drawerScroll.setPrefWidth(430);
        drawerScroll.setMinWidth(400);
        drawerScroll.setVisible(false);
        drawerScroll.setManaged(false);

        HBox content = new HBox(16, left, drawerScroll);
        content.getStyleClass().add("page");
        VBox.setVgrow(content, Priority.ALWAYS);

        table.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> {
            if (b != null && !b.code().equals(selectedCode)) {
                open(b.code());
            }
        });
        state.incidents.addListener((ListChangeListener<IncidentDto>) c -> {
            table.refresh();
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
            scope.getToggles().stream().filter(t -> "All".equals(t.getUserData())).findFirst()
                    .ifPresent(t -> t.setSelected(true));
            open(code);
            table.getItems().stream().filter(i -> i.code().equals(code)).findFirst()
                    .ifPresent(i -> table.getSelectionModel().select(i));
        }
    }

    private int rank(String code) {
        IncidentPriorityDto p = ctx.state().priorities.get(code);
        return p == null ? 999 : p.rank();
    }

    private void applyFilter() {
        String text = search.getText() == null ? "" : search.getText().strip().toLowerCase(Locale.ROOT);
        String sc = scope.getSelectedToggle() == null ? "Active" : (String) scope.getSelectedToggle().getUserData();
        Object sev = severityFilter.getValue();
        Object cat = categoryFilter.getValue();
        filtered.setPredicate(i -> (sc.equals("All") || (sc.equals("Active") == i.isActive()))
                && (!(sev instanceof Severity s) || i.severity() == s)
                && (!(cat instanceof IncidentCategory c) || i.category() == c)
                && (text.isEmpty() || (i.code() + " " + i.title() + " " + i.address() + " " + i.centerCode())
                .toLowerCase(Locale.ROOT).contains(text)));
    }

    // ------------------------------------------------------------------ table

    private void configureTable() {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().add(column("TRIAGE", 70, i -> {
            IncidentPriorityDto p = ctx.state().priorities.get(i.code());
            Label rank = Ui.label(p == null || !i.isActive() ? "-" : "#" + p.rank(), "rank-badge");
            if (p != null && p.rank() == 1 && i.isActive()) {
                rank.getStyleClass().add("first");
            }
            return rank;
        }));
        table.getColumns().add(column("INCIDENT", 330, i -> {
            Label title = Ui.label(i.title(), "text-primary", "text-strong");
            return Ui.row(10, Ui.toneIcon(Icons.category(i.category()), tone(i.severity()), 16, "feed-icon"),
                    Ui.col(2, title, Ui.label(i.code() + "  ·  " + i.category().label(), "text-muted", "text-small")));
        }));
        table.getColumns().add(column("SEVERITY", 100, i -> Ui.severityBadge(i.severity())));
        table.getColumns().add(column("STATUS", 110, i -> Ui.incidentStatusBadge(i.status())));
        table.getColumns().add(column("CENTER", 90, i -> Ui.badge(i.centerCode(), "outline")));
        table.getColumns().add(column("REPORTED", 110, i -> Ui.col(1, Ui.label(Ui.ago(i.reportedAt()), "text-secondary"),
                Ui.label(Ui.time(i.reportedAt()), "text-muted", "text-small"))));
        table.getColumns().add(column("TEAMS", 150, i -> !i.engagedTeams().isEmpty()
                ? Ui.label(String.join(", ", i.engagedTeams()), "text-secondary", "text-small", "mono")
                : i.isActive() ? Ui.badge("Awaiting dispatch", "critical") : Ui.label("-", "text-muted")));
    }

    private TableColumn<IncidentDto, IncidentDto> column(String title, double width, Function<IncidentDto, Node> render) {
        TableColumn<IncidentDto, IncidentDto> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setSortable(false);
        column.setReorderable(false);
        column.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue()));
        column.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(IncidentDto item, boolean empty) {
                super.updateItem(item, empty);
                setText(null);
                setGraphic(empty || item == null ? null : render.apply(item));
            }
        });
        return column;
    }

    private static String tone(Severity severity) {
        String tone = Ui.severityTone(severity);
        return tone.equals("moderate") ? "warning" : tone.equals("low") ? "success" : tone;
    }

    // ------------------------------------------------------------------ details drawer

    private void open(String code) {
        selectedCode = code;
        drawerScroll.setVisible(true);
        drawerScroll.setManaged(true);
        load(code);
    }

    private void close() {
        selectedCode = null;
        details = null;
        drawerScroll.setVisible(false);
        drawerScroll.setManaged(false);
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
        Button close = new Button(null, Ui.icon(MaterialDesignC.CLOSE, 15));
        close.getStyleClass().add("icon-button");
        close.setOnAction(e -> close());

        Label title = Ui.label(i.title(), "card-title");
        title.setWrapText(true);
        title.setStyle("-fx-font-size: 16px;");
        VBox header = Ui.col(10,
                Ui.row(10, Ui.toneIcon(Icons.category(i.category()), tone(i.severity()), 20, "type-icon"),
                        Ui.grow(Ui.col(2, Ui.label(i.code(), "code-text"), Ui.label(i.category().label(), "text-muted", "text-small"))),
                        close),
                title,
                Ui.row(6, Ui.severityBadge(i.severity()), Ui.incidentStatusBadge(i.status()), Ui.badge(i.centerCode(), "outline")));

        IncidentPriorityDto p = ctx.state().priorities.get(i.code());
        VBox facts = Ui.col(8,
                fact("Reported", Ui.dateTime(i.reportedAt()) + " by " + i.reportedBy()),
                fact("Waiting", i.isActive() ? Ui.elapsed(i.reportedAt()) : "-"),
                fact("Address", i.address() == null ? "-" : i.address()),
                fact("Coordinates", i.location().toString()),
                fact("Victims", String.valueOf(i.estimatedVictims())),
                fact("Triage", p == null || !i.isActive() ? "-" : "#" + p.rank() + "  ·  " + Ui.number(p.score(), 1) + "/100"));
        if (p != null && i.isActive()) {
            Label why = Ui.label(p.rationale(), "text-muted", "text-small");
            why.setWrapText(true);
            facts.getChildren().add(why);
        }

        Button allocate = Ui.primary("Allocate resources", MaterialDesignA.ARROW_RIGHT);
        allocate.setDisable(!i.isActive() || !mine);
        allocate.setOnAction(e -> ctx.shell().navigate("allocation", i.code()));
        MenuButton status = new MenuButton("Change status");
        status.getStyleClass().add("btn-ghost");
        for (IncidentStatus target : i.status().manualTransitions()) {
            MenuItem item = new MenuItem(target.label());
            item.setOnAction(e -> changeStatus(i, target));
            status.getItems().add(item);
        }
        status.setDisable(status.getItems().isEmpty() || !mine);
        Button note = Ui.ghost("Add note", MaterialDesignN.NOTE_EDIT_OUTLINE);
        note.setDisable(!ctx.backend().session().role().name().matches("DISPATCHER|SUPERVISOR"));
        note.setOnAction(e -> addNote(i));
        Button onMap = Ui.ghost(null, MaterialDesignM.MAP_MARKER_OUTLINE);
        Ui.tip(onMap, "Show on the live map");
        onMap.setOnAction(e -> ctx.shell().navigate("map", "incident:" + i.code()));
        status.setMinWidth(Region.USE_PREF_SIZE);
        FlowPane actions = new FlowPane(8, 8, allocate, status, note, onMap);
        VBox actionBox = Ui.col(6, actions);
        if (!mine) {
            actionBox.getChildren().add(Ui.label("Handled by center " + i.centerCode() + ": read-only for you.", "form-hint"));
        }

        drawer.getChildren().setAll(header, actionBox, Ui.hline(), Ui.label("DETAILS", "section-label"), facts);
        if (i.description() != null) {
            Label description = Ui.label(i.description(), "text-secondary");
            description.setWrapText(true);
            drawer.getChildren().addAll(Ui.label("CALLER REPORT", "section-label"), description);
        }
        drawer.getChildren().addAll(Ui.hline(), Ui.label("TEAMS (" + details.assignments().size() + ")", "section-label"));
        if (details.assignments().isEmpty()) {
            drawer.getChildren().add(Ui.label("No team has been dispatched yet.", "text-muted", "text-small"));
        }
        for (AssignmentDto a : details.assignments()) {
            drawer.getChildren().add(assignmentRow(a, mine));
        }
        drawer.getChildren().addAll(Ui.hline(), Ui.label("TIMELINE", "section-label"), timeline());
    }

    private HBox fact(String label, String value) {
        Label k = Ui.label(label, "text-muted", "text-small");
        k.setMinWidth(92);
        Label v = Ui.label(value, "text-primary", "text-small");
        v.setWrapText(true);
        return Ui.row(10, k, Ui.grow(v));
    }

    private HBox assignmentRow(AssignmentDto a, boolean mine) {
        String engine = a.engineScore() == null ? "manual dispatch" : "engine " + Ui.number(a.engineScore(), 0) + "/100";
        VBox text = Ui.col(2, Ui.row(8, Ui.label(a.teamCode(), "code-text"), Ui.badge(a.status().label(),
                        a.status().isActive() ? "info" : "neutral"), a.mutualAid() ? Ui.badge("MUTUAL AID", "violet") : new Region()),
                Ui.label(Ui.time(a.assignedAt()) + " · " + engine + (a.etaMinutes() == null ? ""
                        : " · ETA " + Ui.number(a.etaMinutes(), 0) + " min"), "text-muted", "text-small"));
        HBox row = Ui.row(10, Ui.toneIcon(Icons.teamType(a.teamType()), "info", 15, "feed-icon"), Ui.grow(text));
        if (a.status().isActive() && mine) {
            Button recall = Ui.button("Recall", MaterialDesignA.ARROW_U_LEFT_TOP, "btn-danger-ghost");
            recall.getStyleClass().add("btn-small");
            recall.setOnAction(e -> Dialogs.confirm(ctx, "Recall " + a.teamCode() + "?",
                    "The assignment is cancelled and " + a.teamCode() + " receives a RECALL order over JMS.",
                    "Recall team", true, () -> Async.run(
                            () -> ctx.backend().allocation().cancel(ctx.backend().token(), a.id(), "Recalled from console"),
                            done -> ctx.shell().success(a.teamCode() + " recalled"), ctx.shell()::error)));
            row.getChildren().add(recall);
        }
        row.getStyleClass().add("list-row");
        return row;
    }

    private VBox timeline() {
        VBox box = new VBox(0);
        var history = details.history();
        for (int k = history.size() - 1; k >= 0; k--) {
            HistoryEntryDto h = history.get(k);
            Region dotLine = new Region();
            dotLine.getStyleClass().add("timeline-line");
            VBox.setVgrow(dotLine, Priority.ALWAYS);
            Region dot = new Region();
            dot.getStyleClass().add("timeline-dot");
            VBox rail = new VBox(dot, dotLine);
            rail.setAlignment(Pos.TOP_CENTER);
            rail.setMinWidth(12);
            Label what = Ui.label(humanAction(h), "text-primary", "text-small", "text-strong");
            Label detail = Ui.label(h.details() == null ? "" : h.details(), "text-secondary", "text-small");
            detail.setWrapText(true);
            VBox text = Ui.col(2, what, detail, Ui.label(Ui.timeSeconds(h.at()) + " · " + h.actor(), "feed-meta"));
            HBox item = Ui.row(12, rail, Ui.grow(text));
            item.setAlignment(Pos.TOP_LEFT);
            item.getStyleClass().add("timeline-item");
            box.getChildren().add(item);
        }
        return box;
    }

    private static String humanAction(HistoryEntryDto h) {
        return switch (h.action()) {
            case "STATUS_CHANGED" -> (h.fromStatus() == null ? "" : h.fromStatus().label() + " → ")
                    + (h.toStatus() == null ? "" : h.toStatus().label());
            case "TEAM_DISPATCHED" -> "Team dispatched";
            case "TEAM_ON_SCENE" -> "Team on scene";
            case "TEAM_RELEASED" -> "Team released";
            case "TEAM_RECALLED" -> "Team recalled";
            case "ORDER_ACKNOWLEDGED" -> "Order acknowledged";
            case "MUTUAL_AID_REQUESTED" -> "Mutual aid requested";
            case "NOTE" -> "Operator note";
            case "REPORTED" -> "Emergency reported";
            default -> h.action();
        };
    }

    private void changeStatus(IncidentDto incident, IncidentStatus target) {
        TextArea note = new TextArea();
        note.setPromptText("Note for the timeline (optional)");
        note.setPrefRowCount(3);
        note.setWrapText(true);
        Button cancel = Ui.ghost("Cancel", null);
        boolean releases = target == IncidentStatus.RESOLVED || target == IncidentStatus.CANCELLED;
        Button ok = Ui.primary("Set " + target.label().toLowerCase(Locale.ROOT), MaterialDesignC.CHECK);
        VBox body = Ui.col(10, Ui.label(releases && !incident.engagedTeams().isEmpty()
                ? "Engaged teams (" + String.join(", ", incident.engagedTeams()) + ") will be released and recalled to base."
                : "The change is recorded and broadcast to every center.", "dialog-text"), note);
        VBox card = Dialogs.card(incident.code() + ": " + incident.status().label() + " → " + target.label(), null, body, 480,
                cancel, ok);
        cancel.setOnAction(e -> ctx.shell().closeDialog());
        ok.setOnAction(e -> {
            ok.setDisable(true);
            Async.run(() -> ctx.backend().incidents().changeStatus(ctx.backend().token(), incident.code(), target, note.getText()),
                    updated -> {
                        ctx.shell().closeDialog();
                        ctx.shell().success(updated.code() + " is now " + updated.status().label().toLowerCase(Locale.ROOT));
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
        Button cancel = Ui.ghost("Cancel", null);
        Button ok = Ui.primary("Add to timeline", MaterialDesignF.FORMAT_LIST_BULLETED);
        VBox card = Dialogs.card("Add a note to " + incident.code(), null, note, 480, cancel, ok);
        cancel.setOnAction(e -> ctx.shell().closeDialog());
        ok.setOnAction(e -> Async.run(() -> ctx.backend().incidents().addNote(ctx.backend().token(), incident.code(),
                        note.getText()),
                updated -> {
                    ctx.shell().closeDialog();
                    load(incident.code());
                }, ctx.shell()::error));
        ctx.shell().showDialog(card);
    }
}
