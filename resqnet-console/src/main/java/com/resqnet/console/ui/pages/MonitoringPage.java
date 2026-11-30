package com.resqnet.console.ui.pages;

import com.resqnet.common.dto.AgentLinkDto;
import com.resqnet.common.dto.ServiceHealth;
import com.resqnet.common.dto.SystemEventDto;
import com.resqnet.common.dto.SystemStatus;
import com.resqnet.common.model.EventLevel;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.console.service.Async;
import com.resqnet.console.service.ConsoleState;
import com.resqnet.console.ui.AppContext;
import com.resqnet.console.ui.Icons;
import com.resqnet.console.ui.Page;
import com.resqnet.console.ui.Ui;
import com.resqnet.console.ui.dialogs.Dialogs;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.ListChangeListener;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignB;
import org.kordamp.ikonli.materialdesign2.MaterialDesignD;
import org.kordamp.ikonli.materialdesign2.MaterialDesignL;
import org.kordamp.ikonli.materialdesign2.MaterialDesignM;
import org.kordamp.ikonli.materialdesign2.MaterialDesignR;
import org.kordamp.ikonli.materialdesign2.MaterialDesignS;
import org.kordamp.ikonli.materialdesign2.MaterialDesignW;

/** Technical monitoring of the distributed system: services, counters, UDP links and event journal. */
public final class MonitoringPage extends Page {

    private final HBox services = new HBox(14);
    private final HBox counters = new HBox(12);
    private final TableView<AgentLinkDto> links = new TableView<>();
    private final VBox journal = new VBox(0);
    private final ToggleGroup levelFilter = new ToggleGroup();

    public MonitoringPage(AppContext ctx) {
        super(ctx);
    }

    @Override
    public String id() {
        return "monitoring";
    }

    @Override
    public String title() {
        return "System monitoring";
    }

    @Override
    public String subtitle() {
        return "Health of the distributed components, telemetry links and operational journal";
    }

    @Override
    public Ikon icon() {
        return MaterialDesignM.MONITOR_DASHBOARD;
    }

    @Override
    protected Node build() {
        ConsoleState state = ctx.state();
        configureLinks();
        links.setItems(state.links);
        links.setPrefHeight(470);
        links.setPlaceholder(Ui.emptyState(MaterialDesignW.WIFI_OFF, "No field unit yet",
                "Start the field simulator: its units send UDP heartbeats every 2 s."));
        VBox linksCard = Ui.card("Field units: UDP heartbeat links",
                "HMAC-authenticated datagrams; LOST after 8 s of silence; loss measured from sequence gaps",
                Ui.badge("SIMULATION controls", "moderate"), links);
        HBox.setHgrow(linksCard, Priority.ALWAYS);

        HBox chips = new HBox(6);
        for (String f : new String[] {"All", "Warnings", "Critical"}) {
            ToggleButton chip = Ui.chip(f, levelFilter);
            chips.getChildren().add(chip);
            chip.setSelected(f.equals("All"));
        }
        Ui.fixed(chips);
        levelFilter.selectedToggleProperty().addListener((o, a, b) -> {
            if (b == null) {
                a.setSelected(true);
            }
            renderJournal();
        });
        ScrollPane journalScroll = new ScrollPane(journal);
        journalScroll.setFitToWidth(true);
        journalScroll.setPrefHeight(470);
        VBox journalCard = Ui.card("Event journal", "Persisted in PostgreSQL, broadcast over JMS", chips, journalScroll);
        journalCard.setPrefWidth(470);
        journalCard.setMinWidth(400);

        VBox page = new VBox(18, services, counters, new HBox(16, linksCard, journalCard));
        page.getStyleClass().add("page");

        state.system.addListener((o, a, b) -> {
            renderServices();
            renderCounters();
        });
        state.journal.addListener((ListChangeListener<SystemEventDto>) c -> renderJournal());
        renderServices();
        renderCounters();
        renderJournal();
        ScrollPane scroll = new ScrollPane(page);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("page-scroll");
        return scroll;
    }

    @Override
    public void onShow(Object argument) {
        ctx.state().refreshMonitoring();
    }

    // ------------------------------------------------------------------ services

    private void renderServices() {
        services.getChildren().clear();
        SystemStatus status = ctx.state().system.get();
        if (status == null) {
            services.getChildren().add(Ui.label("Waiting for the first health report...", "text-muted"));
            return;
        }
        for (ServiceHealth s : status.services()) {
            Ikon ikon = switch (s.id()) {
                case "database" -> MaterialDesignD.DATABASE_OUTLINE;
                case "messaging" -> MaterialDesignM.MESSAGE_PROCESSING_OUTLINE;
                case "decision-engine" -> MaterialDesignB.BRAIN;
                case "rmi" -> MaterialDesignL.LAN_CONNECT;
                default -> MaterialDesignR.RADIO_TOWER;
            };
            String tone = switch (s.state()) {
                case UP -> "success";
                case DEGRADED -> "warning";
                case DOWN -> "critical";
                case UNKNOWN -> "neutral";
            };
            Label detail = Ui.label(s.detail() == null ? "" : s.detail(), "text-secondary", "text-small");
            detail.setWrapText(true);
            Label endpoint = Ui.label(s.endpoint(), "text-muted", "text-small");
            endpoint.setWrapText(true);
            Label name = Ui.label(s.name(), "text-primary", "text-strong");
            name.setWrapText(true);
            VBox card = new VBox(10,
                    Ui.row(10, Ui.toneIcon(ikon, tone, 19, "kpi-icon"), Ui.spacer(),
                            Ui.fixed(Ui.row(6, Ui.dot(Ui.healthVariant(s.state())), Ui.label(s.state().name(), "text-small",
                                    "text-strong", "text-primary")))),
                    Ui.col(2, name, Ui.label(s.technology(), "text-muted", "text-small")),
                    Ui.row(6, Ui.label(s.latencyMillis() == null ? "-" : Ui.number(s.latencyMillis(), 2), "score-value"),
                            Ui.label("ms probe", "text-muted", "text-small")),
                    detail, endpoint,
                    Ui.label("Since " + Ui.timeSeconds(s.since()) + " · checked " + Ui.ago(s.checkedAt()), "feed-meta"));
            card.getStyleClass().add("card");
            card.setPrefWidth(240);
            card.setMinWidth(200);
            HBox.setHgrow(card, Priority.ALWAYS);
            card.setMaxWidth(Double.MAX_VALUE);
            services.getChildren().add(card);
        }
    }

    private void renderCounters() {
        counters.getChildren().clear();
        SystemStatus status = ctx.state().system.get();
        if (status == null) {
            return;
        }
        Map<String, Long> c = status.counters();
        counters.getChildren().addAll(
                counter(MaterialDesignL.LAN, "RMI calls", c.get("rmi.calls"), c.get("rmi.rejected") + " rejected"),
                counter(MaterialDesignS.SEND, "JMS events", c.get("jms.published"), c.get("jms.dropped") + " dropped"),
                counter(MaterialDesignS.SEND_CIRCLE_OUTLINE, "Dispatch orders", c.get("jms.dispatchOrders"), "JMS queue"),
                counter(MaterialDesignM.MESSAGE_REPLY_TEXT_OUTLINE, "Field reports", c.get("jms.reportsConsumed"), "transacted queue"),
                counter(MaterialDesignB.BRAIN, "CORBA calls", c.get("corba.calls"), c.get("corba.failures") + " failure(s)"),
                counter(MaterialDesignR.RADIO_TOWER, "UDP heartbeats", c.get("udp.accepted"), c.get("udp.rejected") + " rejected"),
                counter(MaterialDesignM.MONITOR_ACCOUNT, "Operators", (long) status.operatorsOnline(),
                        "server up " + uptime(status.serverStartedAt())));
    }

    private static VBox counter(Ikon ikon, String label, Long value, String hint) {
        VBox box = new VBox(6, Ui.row(8, Ui.icon(ikon, 16, "#98a6bf"), Ui.label(label, "kpi-label")),
                Ui.label(value == null ? "-" : String.format(java.util.Locale.ENGLISH, "%,d", value), "score-value"),
                Ui.label(hint, "kpi-hint"));
        box.getStyleClass().add("kpi");
        box.setPrefWidth(160);
        box.setMinWidth(130);
        HBox.setHgrow(box, Priority.ALWAYS);
        box.setMaxWidth(Double.MAX_VALUE);
        return box;
    }

    private static String uptime(Instant startedAt) {
        Duration d = Duration.between(startedAt, Instant.now());
        return d.toHours() > 0 ? d.toHours() + " h " + d.toMinutesPart() + " min" : d.toMinutes() + " min";
    }

    // ------------------------------------------------------------------ UDP links table

    private void configureLinks() {
        links.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        links.getColumns().add(column("UNIT", 90, l -> Ui.label(l.teamCode(), "code-text")));
        links.getColumns().add(column("LINK", 110, l -> Ui.row(6, Ui.dot(Ui.linkVariant(l.link())),
                Ui.label(l.link().label(), "text-small", "text-primary"))));
        links.getColumns().add(column("LAST SEEN", 100, l -> Ui.label(Ui.ago(l.lastSeen()), "text-secondary", "text-small")));
        links.getColumns().add(column("SEQ", 70, l -> Ui.label(String.valueOf(l.lastSequence()), "text-muted", "text-small", "mono")));
        links.getColumns().add(column("RECEIVED / LOST", 120, l -> Ui.label(l.packetsReceived() + " / " + l.packetsMissed()
                + "  (" + Ui.number(l.lossRate() * 100, 1) + "%)", l.packetsMissed() > 0 ? "text-primary" : "text-muted", "text-small")));
        links.getColumns().add(column("REPORTED", 110, l -> l.reportedStatus() == null ? Ui.label("-", "text-muted")
                : Ui.teamStatusBadge(l.reportedStatus())));
        links.getColumns().add(column("BATTERY", 85, l -> Ui.label(l.batteryPercent() == null ? "-" : l.batteryPercent() + "%",
                "text-secondary", "text-small")));
        links.getColumns().add(column("SIMULATION", 150, this::simulationButton));
    }

    private Node simulationButton(AgentLinkDto link) {
        if (link.link() == LinkStatus.LOST) {
            Button restore = Ui.button("Restore link", MaterialDesignW.WIFI, "btn-ghost");
            restore.getStyleClass().add("btn-small");
            restore.setOnAction(e -> Async.run(() -> {
                ctx.backend().monitoring().restoreLink(ctx.backend().token(), link.teamCode());
                return null;
            }, ok -> ctx.shell().success("Restore command sent to " + link.teamCode() + " (simulation topic)"), ctx.shell()::error));
            return restore;
        }
        Button cut = Ui.button("Cut radio link", MaterialDesignW.WIFI_OFF, "btn-danger-ghost");
        cut.getStyleClass().add("btn-small");
        cut.setDisable(link.link() != LinkStatus.ONLINE);
        cut.setOnAction(e -> Dialogs.confirm(ctx, "Simulate a radio failure of " + link.teamCode() + "?",
                "SIMULATION: the field simulator stops the UDP heartbeats of " + link.teamCode()
                        + ". The server must detect the silence (8 s timeout) and raise an alert to every center.",
                "Cut link", true, () -> Async.run(() -> {
                    ctx.backend().monitoring().simulateLinkFailure(ctx.backend().token(), link.teamCode(), 0);
                    return null;
                }, ok -> ctx.shell().toast(EventLevel.WARNING, "Simulation", "Radio link of " + link.teamCode()
                        + " cut: waiting for the server to detect the silence..."), ctx.shell()::error)));
        return cut;
    }

    private static TableColumn<AgentLinkDto, AgentLinkDto> column(String title, double width, Function<AgentLinkDto, Node> render) {
        TableColumn<AgentLinkDto, AgentLinkDto> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setSortable(false);
        column.setReorderable(false);
        column.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue()));
        column.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(AgentLinkDto item, boolean empty) {
                super.updateItem(item, empty);
                setText(null);
                setGraphic(empty || item == null ? null : render.apply(item));
            }
        });
        return column;
    }

    // ------------------------------------------------------------------ journal

    private void renderJournal() {
        String f = levelFilter.getSelectedToggle() == null ? "All" : (String) levelFilter.getSelectedToggle().getUserData();
        journal.getChildren().clear();
        ctx.state().journal.stream()
                .filter(e -> switch (f) {
                    case "Warnings" -> e.level() != EventLevel.INFO;
                    case "Critical" -> e.level() == EventLevel.CRITICAL;
                    default -> true;
                })
                .limit(60)
                .forEach(e -> {
                    Label text = Ui.label(e.message(), "feed-text");
                    text.setMaxWidth(340);
                    HBox item = Ui.row(10, Ui.toneIcon(Icons.level(e.level()), Ui.levelTone(e.level()), 15, "feed-icon"),
                            Ui.grow(Ui.col(3, text, Ui.row(6, Ui.label(Ui.timeSeconds(e.at()), "feed-meta"),
                                    Ui.badge(e.source(), "outline"), e.centerCode() == null ? new Label()
                                            : Ui.label(e.centerCode(), "feed-meta")))));
                    item.setAlignment(Pos.TOP_LEFT);
                    item.getStyleClass().add("feed-item");
                    journal.getChildren().add(item);
                });
        if (journal.getChildren().isEmpty()) {
            journal.getChildren().add(Ui.label("No event for this filter.", "text-muted", "text-small"));
        }
    }
}
