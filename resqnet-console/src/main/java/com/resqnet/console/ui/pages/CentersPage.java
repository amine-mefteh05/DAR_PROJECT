package com.resqnet.console.ui.pages;

import com.resqnet.common.dto.CenterSnapshot;
import com.resqnet.common.dto.MutualAidDto;
import com.resqnet.common.model.MutualAidStatus;
import com.resqnet.console.service.Async;
import com.resqnet.console.service.ConsoleState;
import com.resqnet.console.ui.AppContext;
import com.resqnet.console.ui.Icons;
import com.resqnet.console.ui.Page;
import com.resqnet.console.ui.Ui;
import com.resqnet.console.ui.dialogs.Dialogs;
import java.util.List;
import java.util.Locale;
import javafx.collections.ListChangeListener;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignA;
import org.kordamp.ikonli.materialdesign2.MaterialDesignC;
import org.kordamp.ikonli.materialdesign2.MaterialDesignH;
import org.kordamp.ikonli.materialdesign2.MaterialDesignO;
import org.kordamp.ikonli.materialdesign2.MaterialDesignP;

/** Multi-center coordination: live picture of every center and the mutual-aid workflow. */
public final class CentersPage extends Page {

    private final HBox centers = new HBox(16);
    private final VBox inbox = new VBox(8);
    private final VBox history = new VBox(4);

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
    public String subtitle() {
        return "Shared picture of the three regional centers and mutual aid between them";
    }

    @Override
    public Ikon icon() {
        return MaterialDesignO.OFFICE_BUILDING_OUTLINE;
    }

    @Override
    protected Node build() {
        ConsoleState state = ctx.state();
        VBox inboxCard = Ui.card("Incoming mutual-aid requests",
                "Teams of " + ctx.backend().centerCode() + " requested by other centers (JMS selector on targetCenter)",
                Ui.badge("JMS", "info"), inbox);
        VBox historyCard = Ui.card("Mutual-aid history", "Requests sent and received by your center", null, history);
        HBox.setHgrow(inboxCard, Priority.ALWAYS);
        HBox.setHgrow(historyCard, Priority.ALWAYS);
        inboxCard.setPrefWidth(500);
        historyCard.setPrefWidth(500);
        HBox lower = new HBox(16, inboxCard, historyCard);

        VBox page = new VBox(18, centers, lower);
        page.getStyleClass().add("page");
        state.centers.addListener((ListChangeListener<CenterSnapshot>) c -> renderCenters());
        state.mutualAid.addListener((ListChangeListener<MutualAidDto>) c -> renderAid());
        renderCenters();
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

    private void renderCenters() {
        List<CenterSnapshot> snapshots = ctx.state().centers;
        centers.getChildren().clear();
        for (CenterSnapshot c : snapshots) {
            boolean mine = c.center().code().equals(ctx.backend().centerCode());
            HBox head = Ui.row(12, Ui.toneIcon(MaterialDesignO.OFFICE_BUILDING, mine ? "info" : "neutral", 20, "type-icon"),
                    Ui.grow(Ui.col(2, Ui.row(8, Ui.label(c.center().code(), "code-text", "text-strong"),
                                    mine ? Ui.badge("YOUR CENTER", "info") : Ui.badge(c.center().region(), "outline")),
                            Ui.label(c.center().name(), "text-secondary", "text-small"))));
            VBox stats = Ui.col(12,
                    metric("Active incidents", c.activeIncidents() + (c.criticalIncidents() > 0 ? "  (" + c.criticalIncidents()
                            + " critical)" : ""), c.criticalIncidents() > 0 ? "#ff6b6d" : null),
                    Ui.col(6, metric("Teams available", c.teamsAvailable() + " / " + c.teamsTotal(), null),
                            Ui.bar(c.teamsTotal() == 0 ? 0 : c.teamsAvailable() / (double) c.teamsTotal(), "low")),
                    metric("Teams engaged", String.valueOf(c.teamsEngaged()), null),
                    metric("Units without radio link", String.valueOf(c.teamsOffline()), c.teamsOffline() > 0 ? "#f5c04a" : null),
                    metric("Operators online", String.valueOf(c.operatorsOnline()), null),
                    metric("Mutual aid pending", c.mutualAidPendingIn() + " in  ·  " + c.mutualAidPendingOut() + " out", null));
            HBox phone = Ui.row(6, Ui.icon(MaterialDesignP.PHONE_OUTLINE, 14, "#64738c"),
                    Ui.label(c.center().phone() == null ? "-" : c.center().phone(), "text-muted", "text-small"));
            VBox card = new VBox(16, head, Ui.hline(), stats, phone);
            card.getStyleClass().add("card");
            if (mine) {
                card.setStyle("-fx-border-color: rgba(76,141,255,0.55);");
            }
            HBox.setHgrow(card, Priority.ALWAYS);
            card.setMaxWidth(Double.MAX_VALUE);
            centers.getChildren().add(card);
        }
        if (snapshots.isEmpty()) {
            centers.getChildren().add(Ui.label("Loading centers...", "text-muted"));
        }
    }

    private static HBox metric(String label, String value, String color) {
        Label v = Ui.label(value, "text-primary", "text-strong");
        if (color != null) {
            v.setStyle("-fx-text-fill: " + color + ";");
        }
        return Ui.row(8, Ui.label(label, "text-secondary", "text-small"), Ui.spacer(), v);
    }

    private void renderAid() {
        String me = ctx.backend().centerCode();
        inbox.getChildren().clear();
        history.getChildren().clear();
        List<MutualAidDto> pendingForMe = ctx.state().mutualAid.stream()
                .filter(m -> m.status() == MutualAidStatus.PENDING && m.targetCenter().equals(me)).toList();
        if (pendingForMe.isEmpty()) {
            inbox.getChildren().add(Ui.emptyState(MaterialDesignH.HANDSHAKE_OUTLINE, "No pending request",
                    "When another center needs one of your teams, the request appears here instantly."));
        }
        for (MutualAidDto m : pendingForMe) {
            Label message = Ui.label(m.message() == null ? "No message" : "\"" + m.message() + "\"", "text-secondary", "text-small");
            message.setWrapText(true);
            Button accept = Ui.primary("Accept and dispatch", MaterialDesignC.CHECK);
            accept.setOnAction(e -> Dialogs.confirm(ctx, "Lend " + m.teamCode() + " to " + m.requestingCenter() + "?",
                    m.teamCode() + " is dispatched immediately to " + m.incidentCode() + " (" + m.incidentTitle()
                            + "). The order is sent over the JMS dispatch queue.", "Accept", false,
                    () -> respond(m, true, "Team on its way")));
            Button decline = Ui.button("Decline", MaterialDesignC.CLOSE, "btn-danger-ghost");
            decline.setOnAction(e -> decline(m));
            VBox card = new VBox(10,
                    Ui.row(10, Ui.toneIcon(Icons.category(m.category()), "warning", 16, "feed-icon"),
                            Ui.grow(Ui.col(2, Ui.row(8, Ui.label(m.requestingCenter() + " requests " + m.teamCode(), "text-strong",
                                            "text-primary"), Ui.severityBadge(m.severity())),
                                    Ui.label(m.incidentCode() + " · " + m.incidentTitle(), "text-muted", "text-small"))),
                            Ui.label(Ui.ago(m.createdAt()), "feed-meta")),
                    message,
                    Ui.row(8, Ui.spacer(), decline, accept));
            card.getStyleClass().add("rec-card");
            card.setStyle("-fx-border-color: rgba(245,192,74,0.5);");
            inbox.getChildren().add(card);
        }

        List<MutualAidDto> all = ctx.state().mutualAid.stream().limit(30).toList();
        if (all.isEmpty()) {
            history.getChildren().add(Ui.label("No mutual-aid request yet.", "text-muted", "text-small"));
        }
        for (MutualAidDto m : all) {
            boolean outgoing = m.requestingCenter().equals(me);
            String variant = switch (m.status()) {
                case PENDING -> "moderate";
                case ACCEPTED -> "low";
                case DECLINED -> "critical";
                case CANCELLED -> "neutral";
            };
            HBox row = Ui.row(10, Ui.icon(outgoing ? MaterialDesignA.ARROW_TOP_RIGHT : MaterialDesignA.ARROW_BOTTOM_LEFT,
                            16, outgoing ? "#6ea8ff" : "#c39bff"),
                    Ui.grow(Ui.col(2, Ui.label((outgoing ? "To " + m.targetCenter() : "From " + m.requestingCenter()) + ": "
                                    + m.teamCode() + " for " + m.incidentCode(), "text-primary", "text-small"),
                            Ui.label(Ui.dateTime(m.createdAt()) + (m.respondedBy() == null ? ""
                                    : " · answered by " + m.respondedBy()), "text-muted", "text-small"))),
                    Ui.badge(m.status().name().toLowerCase(Locale.ROOT), variant));
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("list-row");
            history.getChildren().add(row);
        }
    }

    private void decline(MutualAidDto m) {
        TextArea note = new TextArea("No team available right now");
        note.setPrefRowCount(2);
        Button cancel = Ui.ghost("Cancel", null);
        Button ok = Ui.button("Decline request", MaterialDesignC.CLOSE, "btn-danger-ghost");
        VBox card = Dialogs.card("Decline the request of " + m.requestingCenter() + "?", "The requesting center is notified over JMS.",
                note, 460, cancel, ok);
        cancel.setOnAction(e -> ctx.shell().closeDialog());
        ok.setOnAction(e -> {
            ctx.shell().closeDialog();
            respond(m, false, note.getText());
        });
        ctx.shell().showDialog(card);
    }

    private void respond(MutualAidDto m, boolean accept, String note) {
        Async.run(() -> ctx.backend().coordination().respond(ctx.backend().token(), m.id(), accept, note),
                result -> ctx.shell().success("Request #" + result.id() + " " + result.status().name().toLowerCase(Locale.ROOT)),
                ctx.shell()::error);
    }
}
