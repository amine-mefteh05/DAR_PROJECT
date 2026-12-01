package com.resqnet.console.ui.pages;

import com.resqnet.common.dto.CenterSnapshot;
import com.resqnet.common.dto.MutualAidDto;
import com.resqnet.common.model.MutualAidStatus;
import com.resqnet.console.service.Async;
import com.resqnet.console.service.ConsoleState;
import com.resqnet.console.ui.AppContext;
import com.resqnet.console.ui.Page;
import com.resqnet.console.ui.Ui;
import com.resqnet.console.ui.Ui.Tone;
import com.resqnet.console.ui.dialogs.Dialogs;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignH;
import org.kordamp.ikonli.materialdesign2.MaterialDesignO;

/** Multi-center coordination: the three centers side by side, and the mutual-aid workflow between them. */
public final class CentersPage extends Page {

    private final GridPane comparison = new GridPane();
    private final VBox inbox = new VBox();
    private final VBox history = new VBox();

    public CentersPage(AppContext ctx) {
        super(ctx);
    }

    @Override
    public String id() {
        return "centers";
    }

    @Override
    public String title() {
        return "Coordination centers";
    }

    @Override
    public String navLabel() {
        return "Centers";
    }

    @Override
    public String subtitle() {
        return "Situation of each center and mutual aid between them";
    }

    @Override
    public Ikon icon() {
        return MaterialDesignO.OFFICE_BUILDING_OUTLINE;
    }

    @Override
    protected Node build() {
        ConsoleState state = ctx.state();
        String me = ctx.backend().centerCode();
        comparison.setHgap(24);
        comparison.setVgap(0);
        VBox comparisonPanel = Ui.panel("Centers side by side", "Live figures of the three regional coordination centers",
                null, Ui.body(0, comparison));
        VBox inboxPanel = Ui.panel("Requests to your center", "Other centers asking to borrow one of your teams", null, inbox);
        VBox historyPanel = Ui.panel("Mutual-aid history", "Requests sent and received by " + me, null, history);
        HBox.setHgrow(inboxPanel, Priority.ALWAYS);
        HBox.setHgrow(historyPanel, Priority.ALWAYS);
        inboxPanel.setPrefWidth(500);
        historyPanel.setPrefWidth(500);
        HBox lower = new HBox(20, inboxPanel, historyPanel);

        VBox page = new VBox(20, comparisonPanel, lower);
        page.getStyleClass().add("page");
        state.centers.addListener((ListChangeListener<CenterSnapshot>) c -> renderComparison());
        state.mutualAid.addListener((ListChangeListener<MutualAidDto>) c -> renderAid());
        renderComparison();
        renderAid();
        ScrollPane scroll = new ScrollPane(page);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("page-scroll");
        return scroll;
    }

    @Override
    public void onShow(Object argument) {
        ctx.state().refreshMonitoring();
    }

    // ------------------------------------------------------------------ comparison table

    private void renderComparison() {
        List<CenterSnapshot> centers = ctx.state().centers;
        comparison.getChildren().clear();
        comparison.getColumnConstraints().clear();
        if (centers.isEmpty()) {
            comparison.add(Ui.label("Loading the centers...", "text-muted"), 0, 0);
            return;
        }
        ColumnConstraints labels = new ColumnConstraints(170);
        comparison.getColumnConstraints().add(labels);
        for (int k = 0; k < centers.size(); k++) {
            ColumnConstraints column = new ColumnConstraints();
            column.setHgrow(Priority.ALWAYS);
            column.setPercentWidth(-1);
            comparison.getColumnConstraints().add(column);
        }
        String me = ctx.backend().centerCode();
        for (int k = 0; k < centers.size(); k++) {
            CenterSnapshot c = centers.get(k);
            HBox code = Ui.row(8, Ui.code(c.center().code(), "text-strong"));
            if (c.center().code().equals(me)) {
                code.getChildren().add(Ui.tag("Your center", "strong"));
            }
            VBox head = Ui.col(3, code, Ui.wrapped(c.center().name(), "text-small", "text-secondary"));
            head.setPadding(new Insets(0, 0, 10, 0));
            comparison.add(head, k + 1, 0);
        }
        int row = 1;
        row = metric(row, "Open incidents", centers, c -> {
            Label value = Ui.label(String.valueOf(c.activeIncidents()), "mono");
            if (c.criticalIncidents() == 0) {
                return value;
            }
            return Ui.row(6, value, Ui.label("(" + c.criticalIncidents() + " critical)", "text-critical", "text-strong",
                    "text-small"));
        });
        row = metric(row, "Teams available", centers, c -> {
            Label value = Ui.label(c.teamsAvailable() + " of " + c.teamsTotal(), "mono");
            if (c.teamsAvailable() == 0) {
                value.getStyleClass().addAll("text-critical", "text-strong");
            }
            return value;
        });
        row = metric(row, "Teams committed", centers, c -> Ui.label(String.valueOf(c.teamsEngaged()), "mono"));
        row = metric(row, "Units unreachable", centers, c -> c.teamsOffline() == 0
                ? Ui.label("0", "mono")
                : Ui.status(Tone.CRITICAL, c.teamsOffline() + " signal lost"));
        row = metric(row, "Operators on duty", centers, c -> Ui.label(String.valueOf(c.operatorsOnline()), "mono"));
        row = metric(row, "Mutual aid pending", centers, c -> Ui.label(c.mutualAidPendingIn() + " received · "
                + c.mutualAidPendingOut() + " sent", c.mutualAidPendingIn() > 0 ? "text-attention" : "text-secondary",
                "text-small"));
        metric(row, "Phone", centers, c -> Ui.code(c.center().phone() == null ? "–" : c.center().phone()));
    }

    private int metric(int row, String label, List<CenterSnapshot> centers, Function<CenterSnapshot, Node> value) {
        comparison.add(Ui.rule(), 0, row, centers.size() + 1, 1);
        Label name = Ui.label(label, "fact-label");
        GridPane.setMargin(name, new Insets(9, 0, 9, 0));
        comparison.add(name, 0, row + 1);
        for (int k = 0; k < centers.size(); k++) {
            Node node = value.apply(centers.get(k));
            GridPane.setMargin(node, new Insets(9, 0, 9, 0));
            comparison.add(node, k + 1, row + 1);
        }
        return row + 2;
    }

    // ------------------------------------------------------------------ mutual aid

    private void renderAid() {
        String me = ctx.backend().centerCode();
        inbox.getChildren().clear();
        history.getChildren().clear();
        List<MutualAidDto> pendingForMe = ctx.state().mutualAid.stream()
                .filter(m -> m.status() == MutualAidStatus.PENDING && m.targetCenter().equals(me)).toList();
        if (pendingForMe.isEmpty()) {
            inbox.getChildren().add(Ui.empty(MaterialDesignH.HANDSHAKE_OUTLINE, "No pending request",
                    "When another center asks for one of your teams, the request appears here immediately."));
        }
        for (int k = 0; k < pendingForMe.size(); k++) {
            inbox.getChildren().add(request(pendingForMe.get(k), k == pendingForMe.size() - 1));
        }

        List<MutualAidDto> all = ctx.state().mutualAid.stream().limit(30).toList();
        if (all.isEmpty()) {
            history.getChildren().add(Ui.empty(null, "No mutual aid yet", "Requests sent and received will be listed here."));
        }
        for (int k = 0; k < all.size(); k++) {
            MutualAidDto m = all.get(k);
            boolean outgoing = m.requestingCenter().equals(me);
            Tone tone = switch (m.status()) {
                case PENDING -> Tone.ATTENTION;
                case ACCEPTED -> Tone.OK;
                case DECLINED, CANCELLED -> Tone.NEUTRAL;
            };
            String statusText = m.status().name().charAt(0) + m.status().name().substring(1).toLowerCase(Locale.ROOT);
            VBox text = Ui.col(2,
                    Ui.row(8, Ui.label(outgoing ? "Sent to " + m.targetCenter() : "Received from " + m.requestingCenter(),
                            "text-strong", "text-small"), Ui.code(m.teamCode(), "text-xsmall")),
                    Ui.label(m.incidentCode() + " · " + m.incidentTitle(), "text-secondary", "text-small"),
                    Ui.label(Ui.dateTime(m.createdAt()) + (m.respondedBy() == null ? "" : " · answered by " + m.respondedBy()),
                            "text-muted", "text-xsmall"));
            text.setMinWidth(0);
            HBox row = Ui.row(12, Ui.grow(text), Ui.status(tone, statusText));
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("list-row");
            if (k == all.size() - 1) {
                row.getStyleClass().add("last");
            }
            history.getChildren().add(row);
        }
    }

    private VBox request(MutualAidDto m, boolean last) {
        Button accept = Ui.small(Ui.primary("Accept and dispatch", null));
        accept.setOnAction(e -> Dialogs.confirm(ctx, "Lend " + m.teamCode() + " to " + m.requestingCenter() + "?",
                m.teamCode() + " is dispatched immediately to " + m.incidentCode() + " (" + m.incidentTitle() + ").",
                "Accept and dispatch", false, () -> respond(m, true, "Team on its way")));
        Button decline = Ui.small(Ui.danger("Decline", null));
        decline.setOnAction(e -> decline(m));
        VBox box = new VBox(8,
                Ui.row(10, Ui.label(m.requestingCenter() + " requests " + m.teamCode(), "text-strong"),
                        Ui.severity(m.severity()), Ui.spacer(), Ui.label(Ui.ago(m.createdAt()), "text-muted", "text-xsmall")),
                Ui.row(8, Ui.code(m.incidentCode(), "text-xsmall"), Ui.label(m.incidentTitle(), "text-secondary", "text-small")),
                Ui.wrapped(m.message() == null || m.message().isBlank() ? "No message." : "“" + m.message() + "”",
                        "text-secondary", "text-small"),
                Ui.row(8, Ui.spacer(), decline, accept));
        box.getStyleClass().add("list-row");
        if (last) {
            box.getStyleClass().add("last");
        }
        box.setPadding(new Insets(14, 16, 14, 16));
        return box;
    }

    private void decline(MutualAidDto m) {
        TextArea note = new TextArea("No team available right now");
        note.setPrefRowCount(2);
        note.setWrapText(true);
        Button cancel = Ui.secondary("Cancel", null);
        Button ok = Ui.dangerPrimary("Decline request", null);
        VBox card = Dialogs.card("Decline the request of " + m.requestingCenter() + "?",
                "The requesting center is informed immediately and can look for another team.",
                Ui.col(6, Ui.label("Reason", "form-label"), note), 460, cancel, ok);
        cancel.setOnAction(e -> ctx.shell().closeDialog());
        ok.setOnAction(e -> {
            ctx.shell().closeDialog();
            respond(m, false, note.getText());
        });
        ctx.shell().showDialog(card);
    }

    private void respond(MutualAidDto m, boolean accept, String note) {
        Async.run(() -> ctx.backend().coordination().respond(ctx.backend().token(), m.id(), accept, note),
                result -> ctx.shell().success(accept ? result.teamCode() + " lent to " + result.requestingCenter()
                        + " and dispatched" : "Request of " + result.requestingCenter() + " declined"),
                ctx.shell()::error);
    }
}
