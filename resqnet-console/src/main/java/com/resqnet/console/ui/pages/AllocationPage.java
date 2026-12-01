package com.resqnet.console.ui.pages;

import com.resqnet.common.dto.AllocationAdvice;
import com.resqnet.common.dto.AssignmentDto;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.dto.ScoreFactor;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.dto.TeamRecommendation;
import com.resqnet.common.geo.GeoMath;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.console.service.Async;
import com.resqnet.console.service.ConsoleState;
import com.resqnet.console.ui.AppContext;
import com.resqnet.console.ui.Icons;
import com.resqnet.console.ui.Page;
import com.resqnet.console.ui.Ui;
import com.resqnet.console.ui.Ui.Tone;
import com.resqnet.console.ui.dialogs.Dialogs;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import javafx.animation.PauseTransition;
import javafx.collections.ListChangeListener;
import javafx.collections.MapChangeListener;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignA;
import org.kordamp.ikonli.materialdesign2.MaterialDesignC;
import org.kordamp.ikonli.materialdesign2.MaterialDesignM;
import org.kordamp.ikonli.materialdesign2.MaterialDesignR;
import org.kordamp.ikonli.materialdesign2.MaterialDesignT;

/**
 * Resource allocation. The decision engine ranks the teams that can reach an incident and explains each
 * ranking; the operator chooses, and the coordination server validates the dispatch before the order leaves.
 * (Technically: the engine is a Python program reached through CORBA, see the monitoring page.)
 */
public final class AllocationPage extends Page {

    private final VBox queue = new VBox();
    private final VBox detail = new VBox(20);
    private final CheckBox allCenters = new CheckBox("Include other centers");
    private final PauseTransition rerun = new PauseTransition(Duration.millis(900));
    private String selectedCode;
    private AllocationAdvice advice;
    private String engineError;
    private boolean loading;
    private String explained;

    public AllocationPage(AppContext ctx) {
        super(ctx);
    }

    @Override
    public String id() {
        return "allocation";
    }

    @Override
    public String title() {
        return "Resource allocation";
    }

    @Override
    public String navLabel() {
        return "Allocation";
    }

    @Override
    public String subtitle() {
        return "Choose the teams to send to incidents awaiting resources";
    }

    @Override
    public Ikon icon() {
        return MaterialDesignT.TRANSIT_CONNECTION_VARIANT;
    }

    @Override
    protected Node build() {
        ConsoleState state = ctx.state();
        allCenters.selectedProperty().addListener((o, a, b) -> renderQueue());
        allCenters.setMinWidth(Region.USE_PREF_SIZE);
        ScrollPane queueScroll = new ScrollPane(queue);
        queueScroll.setFitToWidth(true);
        VBox left = Ui.panel("Open incidents", "Highest priority first", null, queueScroll);
        left.getChildren().add(1, Ui.body(0, allCenters));
        left.setMinWidth(290);
        left.setPrefWidth(330);
        left.setMaxWidth(360);

        ScrollPane detailScroll = new ScrollPane(detail);
        detailScroll.setFitToWidth(true);
        detailScroll.getStyleClass().add("page-scroll");
        HBox.setHgrow(detailScroll, Priority.ALWAYS);

        HBox page = new HBox(20, left, detailScroll);
        page.getStyleClass().add("page");

        rerun.setOnFinished(e -> {
            if (selectedCode != null && advice != null) {
                recommend(false);
            }
        });
        state.incidents.addListener((ListChangeListener<IncidentDto>) c -> {
            renderQueue();
            renderDetail();
        });
        state.priorities.addListener((MapChangeListener<String, IncidentPriorityDto>) c -> renderQueue());
        state.assignments.addListener((ListChangeListener<AssignmentDto>) c -> {
            renderDetail();
            rerun.playFromStart(); // the fleet changed: ask for a fresh ranking
        });
        renderQueue();
        renderDetail();
        return page;
    }

    @Override
    public void onShow(Object argument) {
        if (argument instanceof String code && code.startsWith("INC")) {
            select(code);
        } else if (selectedCode == null) {
            ctx.state().incidents.stream().filter(this::visibleInQueue)
                    .min(Comparator.comparingInt((IncidentDto i) -> i.engagedTeams().isEmpty() ? 0 : 1)
                            .thenComparingInt(i -> rank(i.code())))
                    .ifPresent(i -> select(i.code()));
        }
    }

    private int rank(String code) {
        IncidentPriorityDto p = ctx.state().priorities.get(code);
        return p == null ? 999 : p.rank();
    }

    private boolean visibleInQueue(IncidentDto i) {
        return i.isActive() && (allCenters.isSelected() || i.centerCode().equals(ctx.backend().centerCode()));
    }

    private void select(String code) {
        selectedCode = code;
        advice = null;
        engineError = null;
        explained = null;
        renderQueue();
        recommend(true);
    }

    // ------------------------------------------------------------------ queue

    private void renderQueue() {
        queue.getChildren().clear();
        List<IncidentDto> items = ctx.state().incidents.stream().filter(this::visibleInQueue)
                .sorted(Comparator.comparingInt((IncidentDto i) -> rank(i.code())).thenComparing(i -> -i.severity().level()))
                .toList();
        if (items.isEmpty()) {
            queue.getChildren().add(Ui.empty(MaterialDesignC.CHECK_ALL, "Nothing to allocate",
                    "Every open incident of your center has its teams."));
            return;
        }
        for (int k = 0; k < items.size(); k++) {
            IncidentDto i = items.get(k);
            Label title = Ui.label(i.title(), "text-strong", "text-small");
            title.setMinWidth(0);
            Label teams = i.engagedTeams().isEmpty() ? Ui.label("No team assigned", "text-attention", "text-xsmall")
                    : Ui.label(i.engagedTeams().size() + " team" + (i.engagedTeams().size() > 1 ? "s" : "") + " assigned",
                    "text-muted", "text-xsmall");
            VBox text = Ui.col(3, Ui.row(8, Ui.code(i.code(), "text-xsmall"), Ui.label(i.centerCode(), "text-muted",
                    "text-xsmall"), Ui.spacer(), Ui.label(Ui.elapsed(i.reportedAt()), "code-text", "text-xsmall")), title, teams);
            text.setMinWidth(0);
            HBox content = new HBox(Ui.grow(text));
            content.getStyleClass().add("row-content");
            HBox row = new HBox(Ui.severityBar(i.severity()), Ui.grow(content));
            row.getStyleClass().addAll("list-row", "flush", "clickable");
            if (i.code().equals(selectedCode)) {
                row.getStyleClass().add("selected");
            }
            if (k == items.size() - 1) {
                row.getStyleClass().add("last");
            }
            row.setOnMouseClicked(e -> select(i.code()));
            queue.getChildren().add(row);
        }
    }

    // ------------------------------------------------------------------ recommendation

    private void recommend(boolean showProgress) {
        String code = selectedCode;
        if (code == null) {
            return;
        }
        loading = showProgress;
        if (showProgress) {
            renderDetail();
        }
        Async.run(() -> ctx.backend().allocation().recommend(ctx.backend().token(), code, 5), result -> {
            if (code.equals(selectedCode)) {
                loading = false;
                advice = result;
                engineError = null;
                renderDetail();
            }
        }, message -> {
            if (code.equals(selectedCode)) {
                loading = false;
                advice = null;
                engineError = message;
                renderDetail();
            }
        });
    }

    private void renderDetail() {
        detail.getChildren().clear();
        IncidentDto incident = selectedCode == null ? null : ctx.state().incident(selectedCode).orElse(null);
        if (incident == null) {
            detail.getChildren().add(Ui.panel(null, null, null, Ui.empty(MaterialDesignT.TRANSIT_CONNECTION_VARIANT,
                    "Select an incident", "The teams able to reach it are ranked here, with the reason for each ranking.")));
            return;
        }
        detail.getChildren().add(summary(incident));
        if (!incident.isActive()) {
            detail.getChildren().add(Ui.notice(Tone.OK, MaterialDesignC.CHECK_CIRCLE_OUTLINE, "No allocation needed",
                    "This incident is " + Ui.incidentStatusText(incident.status()).toLowerCase(Locale.ROOT) + "."));
            return;
        }
        boolean mine = incident.centerCode().equals(ctx.backend().centerCode());
        if (!mine) {
            detail.getChildren().add(Ui.notice(Tone.NEUTRAL, MaterialDesignA.ACCOUNT_LOCK_OUTLINE, null,
                    "This incident is handled by " + incident.centerCode() + ". You can see the recommendations; only "
                            + incident.centerCode() + " can dispatch teams to it."));
        }
        if (loading) {
            ProgressIndicator progress = new ProgressIndicator();
            progress.setPrefSize(22, 22);
            detail.getChildren().add(Ui.panel(null, null, null, Ui.body(0, Ui.row(12, progress,
                    Ui.label("Ranking the teams able to reach this incident...", "text-secondary")))));
        } else if (engineError != null) {
            detail.getChildren().addAll(Ui.notice(Tone.CRITICAL, MaterialDesignA.ALERT_OCTAGON_OUTLINE,
                    "Recommendations unavailable", "The decision engine cannot be reached (" + engineError + "). You can "
                            + "still dispatch manually: the coordination server checks availability and radio contact "
                            + "before any order is sent."), manualDispatch(incident, mine));
        } else if (advice != null) {
            advice.warnings().forEach(w -> detail.getChildren().add(
                    Ui.notice(Tone.ATTENTION, MaterialDesignA.ALERT_OUTLINE, null, w)));
            detail.getChildren().add(recommendations(incident, mine));
            advice.recommendations().stream()
                    .filter(r -> r.teamCode().equals(explained == null ? firstCode() : explained))
                    .findFirst().ifPresent(r -> detail.getChildren().add(explanation(r)));
        }
        detail.getChildren().add(assigned(incident));
    }

    private String firstCode() {
        return advice.recommendations().isEmpty() ? "" : advice.recommendations().get(0).teamCode();
    }

    private VBox summary(IncidentDto i) {
        IncidentPriorityDto p = ctx.state().priorities.get(i.code());
        Button onMap = Ui.iconButton(MaterialDesignM.MAP_MARKER_OUTLINE, "Show on the map");
        onMap.setOnAction(e -> ctx.shell().navigate("map", "incident:" + i.code()));
        Button open = Ui.small(Ui.secondary("Incident details", null));
        open.setOnAction(e -> ctx.shell().navigate("incidents", i.code()));
        HBox top = Ui.row(10, Ui.icon(Icons.category(i.category()), 16, "icon-muted"), Ui.code(i.code()),
                Ui.tag(i.centerCode(), "code"), Ui.label(i.category().label(), "text-muted", "text-small"), Ui.spacer(),
                onMap, open);
        HBox state = Ui.row(16, Ui.severity(i.severity()), Ui.incidentStatus(i.status()));
        HBox facts = Ui.row(28,
                fact("Location", Ui.place(i)),
                fact("Casualties", i.estimatedVictims() + " estimated"),
                fact("Elapsed", Ui.elapsed(i.reportedAt()) + " since report"),
                fact("Teams assigned", i.engagedTeams().isEmpty() ? "None" : String.join(", ", i.engagedTeams())));
        facts.setAlignment(Pos.TOP_LEFT);
        VBox body = Ui.body(10, top, Ui.wrapped(i.title(), "text-large"), state, facts);
        if (p != null) {
            body.getChildren().add(Ui.wrapped("Priority #" + p.rank() + " of open incidents: " + p.rationale(),
                    "text-muted", "text-small"));
        }
        return Ui.panel(null, null, null, body);
    }

    private static VBox fact(String label, String value) {
        Label v = Ui.wrapped(value, "fact-value");
        v.setMaxWidth(260);
        return Ui.col(2, Ui.label(label, "fact-label"), v);
    }

    private VBox recommendations(IncidentDto incident, boolean mine) {
        Button again = Ui.small(Ui.secondary("Recalculate", MaterialDesignR.REFRESH));
        again.setOnAction(e -> recommend(true));
        String subtitle = advice.recommendations().isEmpty() ? "No team can be proposed"
                : advice.suggestedTeamCount() + " team" + (advice.suggestedTeamCount() > 1 ? "s" : "")
                + " suggested for this incident · " + advice.candidatesEvaluated() + " teams considered";
        VBox body = new VBox();
        if (advice.recommendations().isEmpty()) {
            body.getChildren().add(Ui.empty(MaterialDesignA.ACCOUNT_ALERT_OUTLINE, "No team can be dispatched",
                    "Every team able to reach this incident is committed or out of service. Ask another center for "
                            + "mutual aid, or wait for a team to return."));
        } else {
            HBox header = new HBox(12, Ui.width(Ui.overline("#"), 22), Ui.grow(Ui.overline("Team and reason")),
                    Ui.width(Ui.overline("Arrival"), 70), Ui.width(Ui.overline("Match"), 84), Ui.width(new Region(), 110));
            header.getStyleClass().add("list-header");
            body.getChildren().add(header);
            List<TeamRecommendation> list = advice.recommendations();
            for (int k = 0; k < list.size(); k++) {
                body.getChildren().add(recommendationRow(incident, list.get(k), k + 1, mine, k == list.size() - 1));
            }
        }
        VBox panel = Ui.panel("Recommended teams", subtitle, again, body);
        Label footnote = Ui.wrapped("Ranking by the RESQNET decision engine " + advice.engineVersion() + ". The "
                + "coordination server checks availability and radio contact before any order is sent.", "form-hint");
        Ui.tip(footnote, String.format(Locale.ENGLISH, "Computed in %.2f ms by the engine (%.2f ms including the call). "
                        + "%d teams ranked, %d not considered because they are committed, unreachable or out of service.",
                advice.engineComputeMillis(), advice.roundTripMillis(), advice.candidatesEvaluated(),
                advice.candidatesExcluded()));
        VBox.setMargin(footnote, new Insets(0, 16, 12, 16));
        panel.getChildren().add(footnote);
        return panel;
    }

    private HBox recommendationRow(IncidentDto incident, TeamRecommendation r, int rank, boolean mine, boolean last) {
        Label rankLabel = Ui.width(Ui.label(String.valueOf(rank), "code-text"), 22);
        if (rank == 1) {
            rankLabel.getStyleClass().add("text-strong");
        }
        HBox meta = Ui.row(8, Ui.label(r.teamType() == null ? "" : r.teamType().label(), "text-muted", "text-xsmall"),
                Ui.tag(r.centerCode() == null ? "?" : r.centerCode(), "code"));
        if (r.crossCenter()) {
            meta.getChildren().add(Ui.tip(Ui.tag("Mutual aid"), "Belongs to " + r.centerCode() + ": that center must accept the request"));
        }
        Label reason = Ui.wrapped(r.rationale(), "text-secondary", "text-small");
        VBox team = Ui.col(4, Ui.row(8, r.teamType() == null ? new Region() : Ui.icon(Icons.teamType(r.teamType()), 15,
                "icon-muted"), Ui.code(r.teamCode(), "text-strong"), Ui.label(r.teamName(), "text-small")), meta, reason);
        HBox.setHgrow(team, Priority.ALWAYS);
        team.setMinWidth(180);

        VBox arrival = Ui.width(Ui.col(1, Ui.label(Ui.number(r.etaMinutes(), 0) + " min", "mono", "text-small"),
                Ui.label(Ui.number(r.distanceKm(), 1) + " km", "text-muted", "text-xsmall")), 70);
        VBox match = Ui.width(Ui.col(5, Ui.label(Ui.number(r.score(), 0) + " / 100", "mono", "text-small"),
                Ui.meter(r.score() / 100.0, 72)), 84);

        Button action;
        if (r.crossCenter()) {
            action = Ui.small(Ui.secondary("Request aid", null));
            Ui.tip(action, "Ask " + r.centerCode() + " to lend " + r.teamCode());
            action.setOnAction(e -> requestMutualAid(incident, r));
        } else {
            action = Ui.small(rank == 1 ? Ui.primary("Dispatch", null) : Ui.secondary("Dispatch", null));
            Ui.tip(action, "Send " + r.teamCode() + " to " + incident.code());
            action.setOnAction(e -> dispatch(incident, r.teamCode(), r));
        }
        action.setDisable(!mine);
        Ui.stopClicks(action);
        HBox actionBox = Ui.width(new HBox(action), 110);
        actionBox.setAlignment(Pos.TOP_RIGHT);

        HBox content = new HBox(12, rankLabel, team, arrival, match, actionBox);
        content.setAlignment(Pos.TOP_LEFT);
        content.getStyleClass().add("row-content");
        content.setPadding(new Insets(12, 16, 12, 16));
        HBox row = new HBox(Ui.grow(content));
        row.getStyleClass().addAll("list-row", "flush", "clickable");
        if (r.teamCode().equals(explained == null ? firstCode() : explained)) {
            row.getStyleClass().add("selected");
        }
        if (last) {
            row.getStyleClass().add("last");
        }
        row.setOnMouseClicked(e -> {
            explained = r.teamCode();
            renderDetail();
        });
        Ui.tip(row, "Select to see why " + r.teamCode() + " is ranked " + rank);
        return row;
    }

    /** Plain-language explanation of one ranking: each factor, how it was assessed, its weight and its points. */
    private VBox explanation(TeamRecommendation r) {
        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(9);
        ColumnConstraints name = new ColumnConstraints(118);
        ColumnConstraints detailColumn = new ColumnConstraints();
        detailColumn.setHgrow(Priority.ALWAYS);
        ColumnConstraints weight = new ColumnConstraints(60);
        weight.setHalignment(HPos.RIGHT);
        ColumnConstraints points = new ColumnConstraints(70);
        points.setHalignment(HPos.RIGHT);
        grid.getColumnConstraints().addAll(name, detailColumn, weight, points);
        grid.addRow(0, Ui.overline("Factor"), Ui.overline("How it was assessed"), Ui.overline("Weight"),
                Ui.overline("Points"));
        int row = 1;
        for (ScoreFactor f : r.factors()) {
            grid.addRow(row++, Ui.label(f.label(), "text-strong", "text-small"),
                    Ui.wrapped(f.detail() == null ? "" : f.detail(), "text-secondary", "text-small"),
                    Ui.label(Ui.number(f.weight() * 100, 0) + " %", "mono", "text-small"),
                    Ui.label("+" + Ui.number(f.contribution(), 1), "mono", "text-small"));
        }
        grid.add(Ui.rule(), 0, row++, 4, 1);
        grid.add(Ui.label("Match score", "text-strong", "text-small"), 0, row);
        grid.add(Ui.label(Ui.number(r.score(), 0) + " / 100", "mono", "text-strong", "text-small"), 3, row);
        return Ui.panel("Why " + r.teamCode() + " is proposed",
                "Each factor is scored from 0 to 1, then weighted according to the severity of the incident",
                null, Ui.body(0, grid));
    }

    private void dispatch(IncidentDto incident, String teamCode, TeamRecommendation r) {
        String arrival = r == null ? "" : String.format(Locale.ENGLISH, "Estimated arrival %.0f min (%.1f km). ",
                r.etaMinutes(), r.distanceKm());
        Dialogs.confirm(ctx, "Dispatch " + teamCode + " to " + incident.code() + "?",
                arrival + "The coordination server checks that the team is still available and reachable, records the "
                        + "assignment, then sends the order to the unit.",
                "Dispatch " + teamCode, false,
                () -> Async.run(() -> ctx.backend().allocation().dispatch(ctx.backend().token(), incident.code(), teamCode),
                        a -> ctx.shell().success(teamCode + " dispatched to " + incident.code() + ". The order has been sent "
                                + "to the unit."),
                        message -> {
                            ctx.shell().error(message);
                            recommend(false);
                        }));
    }

    private void requestMutualAid(IncidentDto incident, TeamRecommendation r) {
        TextArea message = new TextArea("Requesting " + r.teamCode() + " for: " + incident.title());
        message.setPrefRowCount(3);
        message.setWrapText(true);
        Button cancel = Ui.secondary("Cancel", null);
        Button send = Ui.primary("Send request", null);
        VBox card = Dialogs.card("Request " + r.teamCode() + " from " + r.centerCode() + "?",
                r.teamCode() + " belongs to " + r.centerCode() + ". The request reaches that center immediately; the team "
                        + "is dispatched as soon as they accept.", Ui.col(6, Ui.label("Message", "form-label"), message),
                500, cancel, send);
        cancel.setOnAction(e -> ctx.shell().closeDialog());
        send.setOnAction(e -> Async.run(() -> ctx.backend().coordination().requestMutualAid(ctx.backend().token(),
                        incident.code(), r.teamCode(), message.getText()),
                aid -> {
                    ctx.shell().closeDialog();
                    ctx.shell().success("Request sent to " + aid.targetCenter() + " for " + aid.teamCode());
                }, ctx.shell()::error));
        ctx.shell().showDialog(card);
    }

    /** Degraded mode: the engine is unreachable, the operator dispatches from the nearest available teams. */
    private VBox manualDispatch(IncidentDto incident, boolean mine) {
        List<TeamDto> candidates = ctx.state().teams.stream()
                .filter(t -> t.centerCode().equals(ctx.backend().centerCode()))
                .filter(t -> t.status().isDispatchable() && t.link() == LinkStatus.ONLINE)
                .sorted(Comparator.comparingDouble(t -> GeoMath.haversineKm(t.position(), incident.location())))
                .toList();
        VBox list = new VBox();
        for (int k = 0; k < candidates.size(); k++) {
            TeamDto t = candidates.get(k);
            double km = GeoMath.haversineKm(t.position(), incident.location());
            Button go = Ui.small(Ui.secondary("Dispatch", null));
            go.setDisable(!mine);
            go.setOnAction(e -> dispatch(incident, t.code(), null));
            HBox row = Ui.row(12, Ui.icon(Icons.teamType(t.type()), 16, "icon-muted"),
                    Ui.grow(Ui.col(2, Ui.row(8, Ui.code(t.code(), "text-strong"), Ui.label(t.name(), "text-small")),
                            Ui.label(t.type().label() + " · " + Ui.number(km, 1) + " km in a straight line", "text-muted",
                                    "text-xsmall"))), go);
            row.getStyleClass().add("list-row");
            if (k == candidates.size() - 1) {
                row.getStyleClass().add("last");
            }
            list.getChildren().add(row);
        }
        if (candidates.isEmpty()) {
            list.getChildren().add(Ui.empty(null, "No team available in your center", null));
        }
        return Ui.panel("Manual dispatch", "Available teams of your center, nearest first", null, list);
    }

    private VBox assigned(IncidentDto incident) {
        VBox list = new VBox();
        List<AssignmentDto> assignments = ctx.state().assignments.stream()
                .filter(a -> a.incidentCode().equals(incident.code())).toList();
        for (int k = 0; k < assignments.size(); k++) {
            AssignmentDto a = assignments.get(k);
            String origin = a.engineScore() == null ? "manual dispatch" : "recommended " + Ui.number(a.engineScore(), 0) + "/100";
            HBox row = Ui.row(12, a.teamType() == null ? new Region() : Ui.icon(Icons.teamType(a.teamType()), 16, "icon-muted"),
                    Ui.width(Ui.code(a.teamCode(), "text-strong"), 64),
                    Ui.width(new HBox(Ui.status(Tone.ACTIVE, a.status().label())), 120),
                    Ui.grow(Ui.label("Dispatched " + Ui.ago(a.assignedAt()) + " by " + a.assignedBy() + " · " + origin,
                            "text-muted", "text-small")),
                    a.mutualAid() ? Ui.tag("Mutual aid") : new Region());
            row.getStyleClass().add("list-row");
            if (k == assignments.size() - 1) {
                row.getStyleClass().add("last");
            }
            list.getChildren().add(row);
        }
        if (assignments.isEmpty()) {
            list.getChildren().add(Ui.body(0, Ui.label("No team assigned to this incident yet.", "text-muted", "text-small")));
        }
        return Ui.panel("Assigned teams", "Status reported by the units in the field", null, list);
    }
}
