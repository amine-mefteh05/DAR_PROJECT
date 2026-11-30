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
import com.resqnet.console.ui.dialogs.Dialogs;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import javafx.animation.PauseTransition;
import javafx.collections.ListChangeListener;
import javafx.collections.MapChangeListener;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignA;
import org.kordamp.ikonli.materialdesign2.MaterialDesignB;
import org.kordamp.ikonli.materialdesign2.MaterialDesignC;
import org.kordamp.ikonli.materialdesign2.MaterialDesignH;
import org.kordamp.ikonli.materialdesign2.MaterialDesignM;
import org.kordamp.ikonli.materialdesign2.MaterialDesignR;
import org.kordamp.ikonli.materialdesign2.MaterialDesignS;
import org.kordamp.ikonli.materialdesign2.MaterialDesignT;

/**
 * Resource allocation: the Python decision engine (CORBA) ranks the candidate teams with an explainable
 * score; the operator confirms and the Java server validates and commits the dispatch.
 */
public final class AllocationPage extends Page {

    private final VBox queue = new VBox(4);
    private final VBox detail = new VBox(16);
    private final CheckBox allCenters = new CheckBox("Show other centers");
    private final PauseTransition rerun = new PauseTransition(Duration.millis(900));
    private String selectedCode;
    private AllocationAdvice advice;
    private String engineError;
    private boolean loading;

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
    public String subtitle() {
        return "Decision engine recommendations (Python over CORBA), validated and committed by the Java server";
    }

    @Override
    public Ikon icon() {
        return MaterialDesignT.TRANSIT_CONNECTION_VARIANT;
    }

    @Override
    protected Node build() {
        ConsoleState state = ctx.state();
        allCenters.getStyleClass().add("text-small");
        allCenters.selectedProperty().addListener((o, a, b) -> renderQueue());
        ScrollPane queueScroll = new ScrollPane(queue);
        queueScroll.setFitToWidth(true);
        VBox.setVgrow(queueScroll, Priority.ALWAYS);
        VBox left = Ui.card("Awaiting resources", "Active incidents, by triage rank", null, queueScroll);
        left.getChildren().add(1, allCenters);
        left.setPrefWidth(390);
        left.setMinWidth(360);

        ScrollPane detailScroll = new ScrollPane(detail);
        detailScroll.setFitToWidth(true);
        detailScroll.getStyleClass().add("page-scroll");
        HBox.setHgrow(detailScroll, Priority.ALWAYS);

        HBox page = new HBox(18, left, detailScroll);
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
            rerun.playFromStart(); // the fleet changed: refresh the engine advice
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
                    .min(Comparator.comparingInt(i -> rank(i.code()))).ifPresent(i -> select(i.code()));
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
            queue.getChildren().add(Ui.emptyState(MaterialDesignC.CHECK_ALL, "Nothing to allocate",
                    "Every active incident of your center has resources."));
        }
        for (IncidentDto i : items) {
            IncidentPriorityDto p = ctx.state().priorities.get(i.code());
            Label rank = Ui.label(p == null ? "-" : "#" + p.rank(), "rank-badge");
            if (p != null && p.rank() == 1) {
                rank.getStyleClass().add("first");
            }
            Region bar = new Region();
            bar.setMinSize(4, 36);
            bar.setMaxSize(4, 36);
            bar.setStyle("-fx-background-color: " + Ui.severityColor(i.severity()) + "; -fx-background-radius: 2;");
            Label title = Ui.label(i.title(), "text-primary", "text-small", "text-strong");
            title.setMaxWidth(230);
            Node teams = i.engagedTeams().isEmpty() ? Ui.badge("No team", "critical")
                    : Ui.label(i.engagedTeams().size() + " team(s) engaged", "text-muted", "text-small");
            VBox text = Ui.col(3, Ui.row(6, Ui.label(i.code(), "code-text"), Ui.label(i.centerCode(), "text-muted", "text-small")),
                    title, teams);
            HBox row = Ui.row(10, rank, bar, Ui.grow(text));
            row.getStyleClass().add("list-row");
            if (i.code().equals(selectedCode)) {
                row.getStyleClass().add("selected");
            }
            row.setOnMouseClicked(e -> select(i.code()));
            queue.getChildren().add(row);
        }
    }

    // ------------------------------------------------------------------ CORBA recommendation

    private void recommend(boolean showSpinner) {
        String code = selectedCode;
        if (code == null) {
            return;
        }
        loading = showSpinner;
        if (showSpinner) {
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
            detail.getChildren().add(Ui.emptyState(MaterialDesignT.TRANSIT_CONNECTION_VARIANT, "Select an incident",
                    "The decision engine ranks the available teams for it."));
            return;
        }
        detail.getChildren().add(incidentHeader(incident));
        if (!incident.isActive()) {
            detail.getChildren().add(banner("error-banner", MaterialDesignC.CHECK_CIRCLE_OUTLINE, "#3dd68c",
                    "This incident is " + incident.status().label().toLowerCase(Locale.ROOT) + ": no allocation needed."));
            return;
        }
        if (loading) {
            ProgressIndicator spinner = new ProgressIndicator();
            spinner.setPrefSize(26, 26);
            detail.getChildren().add(Ui.row(12, spinner, Ui.label("Asking the decision engine over CORBA/IIOP...", "text-secondary")));
        } else if (engineError != null) {
            detail.getChildren().add(engineDown(incident));
        } else if (advice != null) {
            detail.getChildren().add(engineBanner());
            advice.warnings().forEach(w -> detail.getChildren().add(
                    banner("warning-banner", MaterialDesignA.ALERT_OUTLINE, "#f5c04a", w)));
            FlowPane cards = new FlowPane(14, 14);
            List<TeamRecommendation> recommendations = advice.recommendations();
            for (int k = 0; k < recommendations.size(); k++) {
                cards.getChildren().add(recommendationCard(incident, recommendations.get(k), k + 1));
            }
            if (recommendations.isEmpty()) {
                cards.getChildren().add(Ui.emptyState(MaterialDesignA.ACCOUNT_ALERT_OUTLINE, "No dispatchable team",
                        "Every reachable team is engaged or out of service. Consider mutual aid or wait for a team to return."));
            }
            detail.getChildren().addAll(Ui.label("RECOMMENDED TEAMS", "section-label"), cards);
        }
        detail.getChildren().add(assignmentsCard(incident));
    }

    private VBox incidentHeader(IncidentDto i) {
        Label title = Ui.label(i.title(), "card-title");
        title.setStyle("-fx-font-size: 17px;");
        IncidentPriorityDto p = ctx.state().priorities.get(i.code());
        Button refresh = Ui.ghost("Ask the engine again", MaterialDesignR.REFRESH);
        refresh.setOnAction(e -> recommend(true));
        Button onMap = Ui.ghost(null, MaterialDesignM.MAP_MARKER_OUTLINE);
        Ui.tip(onMap, "Show on the live map");
        onMap.setOnAction(e -> ctx.shell().navigate("map", "incident:" + i.code()));
        HBox facts = Ui.row(18,
                fact(MaterialDesignM.MAP_MARKER_OUTLINE, i.address() == null ? i.location().toString() : i.address()),
                fact(MaterialDesignA.ACCOUNT_INJURY_OUTLINE, i.estimatedVictims() + " victim(s)"),
                fact(MaterialDesignT.TIMER_SAND, "waiting " + Ui.elapsed(i.reportedAt())),
                fact(MaterialDesignA.ACCOUNT_GROUP_OUTLINE, i.engagedTeams().isEmpty() ? "no team engaged"
                        : String.join(", ", i.engagedTeams())));
        VBox box = Ui.col(10,
                Ui.row(12, Ui.toneIcon(Icons.category(i.category()), tone(i), 20, "type-icon"),
                        Ui.grow(Ui.col(3, Ui.row(8, Ui.label(i.code(), "code-text"), Ui.severityBadge(i.severity()),
                                Ui.incidentStatusBadge(i.status()), Ui.badge(i.centerCode(), "outline")), title)),
                        onMap, refresh),
                facts);
        if (p != null) {
            Label why = Ui.label("Triage #" + p.rank() + " (" + Ui.number(p.score(), 0) + "/100): " + p.rationale(),
                    "text-muted", "text-small");
            why.setWrapText(true);
            box.getChildren().add(why);
        }
        box.getStyleClass().add("card");
        return box;
    }

    private static HBox fact(Ikon ikon, String text) {
        return Ui.row(6, Ui.icon(ikon, 15, "#98a6bf"), Ui.label(text, "text-secondary", "text-small"));
    }

    private HBox engineBanner() {
        Label summary = Ui.label(advice.summary(), "text-primary", "text-strong");
        summary.setWrapText(true);
        Label metrics = Ui.label(String.format(Locale.ENGLISH,
                "Engine %s  ·  computed in %.2f ms (Python)  ·  IIOP round trip %.2f ms (Java)  ·  %d evaluated, %d excluded  ·  %d team(s) advised",
                advice.engineVersion(), advice.engineComputeMillis(), advice.roundTripMillis(), advice.candidatesEvaluated(),
                advice.candidatesExcluded(), advice.suggestedTeamCount()), "text-secondary", "text-small");
        metrics.setWrapText(true);
        HBox banner = Ui.row(12, Ui.toneIcon(MaterialDesignB.BRAIN, "violet", 20, "kpi-icon"),
                Ui.grow(Ui.col(3, summary, metrics)), Ui.badge("CORBA", "violet"));
        banner.getStyleClass().add("engine-banner");
        return banner;
    }

    private VBox recommendationCard(IncidentDto incident, TeamRecommendation r, int rank) {
        boolean mine = incident.centerCode().equals(ctx.backend().centerCode());
        Label rankLabel = Ui.label(String.valueOf(rank), "rank-badge");
        if (rank == 1) {
            rankLabel.getStyleClass().add("first");
        }
        HBox tags = Ui.row(6, Ui.label(r.teamType() == null ? "" : r.teamType().label(), "text-muted", "text-small"),
                Ui.badge(r.centerCode() == null ? "?" : r.centerCode(), "outline"));
        if (r.crossCenter()) {
            tags.getChildren().add(Ui.badge("MUTUAL AID", "violet"));
        }
        VBox score = Ui.col(0, Ui.label(Ui.number(r.score(), 0), "score-value"), Ui.label("/ 100", "text-muted", "text-small"));
        score.setAlignment(Pos.CENTER_RIGHT);
        Ui.fixed(score);
        HBox head = Ui.row(12, rankLabel,
                Ui.toneIcon(r.teamType() == null ? MaterialDesignA.ACCOUNT : Icons.teamType(r.teamType()), "info", 19, "type-icon"),
                Ui.grow(Ui.col(3, Ui.row(8, Ui.label(r.teamCode(), "code-text", "text-strong")),
                        Ui.label(r.teamName(), "text-secondary", "text-small"), tags)), score);

        HBox metrics = Ui.row(14, fact(MaterialDesignT.TIMER_OUTLINE, "ETA " + Ui.number(r.etaMinutes(), 1) + " min"),
                fact(MaterialDesignM.MAP_MARKER_DISTANCE, Ui.number(r.distanceKm(), 1) + " km by road"));
        Label rationale = Ui.label(r.rationale(), "text-secondary", "text-small");
        rationale.setWrapText(true);

        VBox factors = new VBox(7);
        for (ScoreFactor f : r.factors()) {
            Label name = Ui.label(f.label(), "factor-label");
            name.setMinWidth(112);
            name.setPrefWidth(112);
            HBox bar = Ui.grow(Ui.row(0, Ui.grow(Ui.bar(f.normalized(), f.normalized() > 0.75 ? "low"
                    : f.normalized() > 0.4 ? "accent" : "high"))));
            Label weight = Ui.label("×" + Ui.number(f.weight(), 2), "factor-detail", "mono");
            weight.setMinWidth(44);
            Label points = Ui.label("+" + Ui.number(f.contribution(), 1), "factor-label", "mono");
            points.setMinWidth(44);
            points.setAlignment(Pos.CENTER_RIGHT);
            HBox row = Ui.row(10, name, bar, weight, points);
            Ui.tip(row, f.detail());
            factors.getChildren().add(row);
        }

        Button action;
        if (r.crossCenter()) {
            action = Ui.button("Request mutual aid from " + r.centerCode(), MaterialDesignH.HANDSHAKE_OUTLINE, "btn-ghost");
            action.setOnAction(e -> requestMutualAid(incident, r));
        } else {
            action = Ui.primary("Dispatch " + r.teamCode(), MaterialDesignS.SEND);
            action.setOnAction(e -> dispatch(incident, r.teamCode(), r));
        }
        action.setMaxWidth(Double.MAX_VALUE);
        action.setDisable(!mine);
        if (!mine) {
            Ui.tip(action, "Only " + incident.centerCode() + " can dispatch teams to this incident");
        }

        VBox card = new VBox(12, head, metrics, rationale, Ui.hline(), Ui.label("SCORE BREAKDOWN", "section-label"),
                factors, action);
        card.getStyleClass().add("rec-card");
        if (rank == 1) {
            card.getStyleClass().add("best");
        }
        card.setPrefWidth(370);
        card.setMinWidth(330);
        return card;
    }

    private void dispatch(IncidentDto incident, String teamCode, TeamRecommendation r) {
        String detail = r == null ? "Manual dispatch (no engine advice)."
                : String.format(Locale.ENGLISH, "Engine score %.0f/100, ETA %.0f min.", r.score(), r.etaMinutes());
        Dialogs.confirm(ctx, "Dispatch " + teamCode + " to " + incident.code() + "?",
                detail + " The Java server validates availability and radio link, records the assignment, "
                        + "then sends the order to the unit over the JMS dispatch queue.",
                "Dispatch " + teamCode, false,
                () -> Async.run(() -> ctx.backend().allocation().dispatch(ctx.backend().token(), incident.code(), teamCode),
                        a -> ctx.shell().success(teamCode + " dispatched to " + incident.code() + ": order sent over JMS"),
                        message -> {
                            ctx.shell().error(message);
                            recommend(false);
                        }));
    }

    private void requestMutualAid(IncidentDto incident, TeamRecommendation r) {
        TextArea message = new TextArea("Requesting " + r.teamCode() + " for " + incident.title().toLowerCase(Locale.ROOT));
        message.setPrefRowCount(3);
        message.setWrapText(true);
        Button cancel = Ui.ghost("Cancel", null);
        Button send = Ui.primary("Send request", MaterialDesignS.SEND);
        VBox card = Dialogs.card("Mutual aid from " + r.centerCode(),
                r.teamCode() + " belongs to " + r.centerCode() + ". The request is delivered to that center over JMS "
                        + "(message selector on targetCenter); if accepted, the team is dispatched immediately.",
                message, 500, cancel, send);
        cancel.setOnAction(e -> ctx.shell().closeDialog());
        send.setOnAction(e -> Async.run(() -> ctx.backend().coordination().requestMutualAid(ctx.backend().token(),
                        incident.code(), r.teamCode(), message.getText()),
                aid -> {
                    ctx.shell().closeDialog();
                    ctx.shell().success("Mutual-aid request #" + aid.id() + " sent to " + aid.targetCenter());
                }, ctx.shell()::error));
        ctx.shell().showDialog(card);
    }

    /** Graceful degradation: the engine is unreachable, the operator can still dispatch manually. */
    private VBox engineDown(IncidentDto incident) {
        VBox box = new VBox(12);
        box.getChildren().add(banner("error-banner", MaterialDesignA.ALERT_OCTAGON_OUTLINE, "#ff6b6d",
                "Decision engine unavailable: " + engineError + ". Manual dispatch remains possible; the Java server still "
                        + "validates every assignment."));
        TeamDto[] candidates = ctx.state().teams.stream()
                .filter(t -> t.centerCode().equals(ctx.backend().centerCode()))
                .filter(t -> t.status().isDispatchable() && t.link() == LinkStatus.ONLINE)
                .sorted(Comparator.comparingDouble(t -> GeoMath.haversineKm(t.position(), incident.location())))
                .toArray(TeamDto[]::new);
        VBox list = new VBox(4);
        for (TeamDto t : candidates) {
            double km = GeoMath.haversineKm(t.position(), incident.location());
            Button go = Ui.button("Dispatch", MaterialDesignS.SEND, "btn-ghost");
            go.getStyleClass().add("btn-small");
            go.setOnAction(e -> dispatch(incident, t.code(), null));
            HBox row = Ui.row(10, Ui.toneIcon(Icons.teamType(t.type()), "info", 15, "feed-icon"),
                    Ui.grow(Ui.col(2, Ui.label(t.code() + "  ·  " + t.name(), "text-primary", "text-small"),
                            Ui.label(t.type().label() + " · " + Ui.number(km, 1) + " km straight line", "text-muted", "text-small"))), go);
            row.getStyleClass().add("list-row");
            list.getChildren().add(row);
        }
        if (candidates.length == 0) {
            list.getChildren().add(Ui.label("No reachable team available in your center.", "text-muted"));
        }
        box.getChildren().add(Ui.card("Manual dispatch", "Available teams of your center, closest first", null, list));
        return box;
    }

    private VBox assignmentsCard(IncidentDto incident) {
        VBox list = new VBox(4);
        ctx.state().assignments.stream().filter(a -> a.incidentCode().equals(incident.code())).forEach(a -> {
            String engine = a.engineScore() == null ? "manual" : "engine " + Ui.number(a.engineScore(), 0) + "/100";
            HBox row = Ui.row(10, Ui.toneIcon(Icons.teamType(a.teamType()), "info", 15, "feed-icon"),
                    Ui.grow(Ui.col(2, Ui.row(8, Ui.label(a.teamCode(), "code-text"), Ui.badge(a.status().label(),
                                    a.status().name().equals("ON_SCENE") ? "violet" : "info"),
                            a.mutualAid() ? Ui.badge("MUTUAL AID", "violet") : new Region()),
                            Ui.label("Dispatched " + Ui.ago(a.assignedAt()) + " by " + a.assignedBy() + " · " + engine,
                                    "text-muted", "text-small"))));
            row.getStyleClass().add("list-row");
            list.getChildren().add(row);
        });
        if (list.getChildren().isEmpty()) {
            list.getChildren().add(Ui.label("No team engaged on this incident yet.", "text-muted", "text-small"));
        }
        return Ui.card("Engaged teams", "Live status reported by the units over JMS", null, list);
    }

    private static HBox banner(String style, Ikon ikon, String color, String text) {
        Label label = Ui.label(text, "text-primary", "text-small");
        label.setWrapText(true);
        HBox box = Ui.row(10, Ui.icon(ikon, 17, color), Ui.grow(label));
        box.getStyleClass().add(style);
        return box;
    }

    private static String tone(IncidentDto i) {
        String tone = Ui.severityTone(i.severity());
        return tone.equals("moderate") ? "warning" : tone.equals("low") ? "success" : tone;
    }
}
