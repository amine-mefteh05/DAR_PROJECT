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
import com.resqnet.console.ui.Page;
import com.resqnet.console.ui.Ui;
import com.resqnet.console.ui.dialogs.Dialogs;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableView;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignM;
import org.kordamp.ikonli.materialdesign2.MaterialDesignW;

/**
 * Technical monitoring of the distributed system, for administrators: service probes (JDBC, JMS, CORBA, RMI,
 * UDP), traffic counters, UDP telemetry links with the failure simulation, and the full event journal.
 */
public final class MonitoringPage extends Page {

    private final VBox services = new VBox();
    private final HBox traffic = new HBox();
    private final TableView<AgentLinkDto> links = new TableView<>();
    private final VBox journal = new VBox();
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
    public String navLabel() {
        return "Monitoring";
    }

    @Override
    public String subtitle() {
        return "Technical status of the distributed services, for administrators";
    }

    @Override
    public Ikon icon() {
        return MaterialDesignM.MONITOR_DASHBOARD;
    }

    @Override
    protected Node build() {
        ConsoleState state = ctx.state();
        VBox servicesPanel = Ui.panel("Services", "Probed every 5 s by the coordination server", null, services);
        traffic.getStyleClass().add("strip");
        VBox trafficBlock = Ui.col(8, Ui.overline("Traffic since the coordination server started"), traffic);

        configureLinks();
        links.setItems(state.links);
        links.getStyleClass().add("compact");
        links.setPrefHeight(470);
        links.setPlaceholder(Ui.empty(MaterialDesignW.WIFI_OFF, "No field unit yet",
                "Start the field simulator: each unit sends a UDP heartbeat every 2 s."));
        VBox linksPanel = Ui.panel("Field units: UDP telemetry",
                "HMAC-signed heartbeats every 2 s; a unit is declared lost after 8 s of silence", null, links);
        linksPanel.getChildren().add(Ui.body(0, Ui.wrapped("The Simulation column drives the field simulator: cutting a "
                + "link stops a unit's heartbeats so that the detection of the failure can be demonstrated.", "form-hint")));
        HBox.setHgrow(linksPanel, Priority.ALWAYS);

        Ui.Segment all = new Ui.Segment("All", levelFilter, "All");
        Ui.Segment warnings = new Ui.Segment("Warnings", levelFilter, "Warnings");
        Ui.Segment critical = new Ui.Segment("Critical", levelFilter, "Critical");
        all.setSelected(true);
        Ui.keepSelection(levelFilter);
        levelFilter.selectedToggleProperty().addListener((o, a, b) -> renderJournal());
        ScrollPane journalScroll = new ScrollPane(journal);
        journalScroll.setFitToWidth(true);
        journalScroll.setPrefHeight(470);
        VBox journalPanel = Ui.panel("Event journal", "Stored in PostgreSQL and broadcast over JMS", null, journalScroll);
        journalPanel.getChildren().add(1, Ui.body(0, Ui.segmented(all, warnings, critical)));
        journalPanel.setPrefWidth(420);
        journalPanel.setMinWidth(360);

        VBox page = new VBox(20, servicesPanel, trafficBlock, new HBox(20, linksPanel, journalPanel));
        page.getStyleClass().add("page");

        state.system.addListener((o, a, b) -> {
            renderServices();
            renderTraffic();
        });
        state.journal.addListener((ListChangeListener<SystemEventDto>) c -> renderJournal());
        state.journal.addListener((ListChangeListener<SystemEventDto>) c -> updateCounts(all, warnings, critical));
        renderServices();
        renderTraffic();
        renderJournal();
        updateCounts(all, warnings, critical);
        ScrollPane scroll = new ScrollPane(page);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("page-scroll");
        return scroll;
    }

    @Override
    public void onShow(Object argument) {
        ctx.state().refreshMonitoring();
    }

    private void updateCounts(Ui.Segment all, Ui.Segment warnings, Ui.Segment critical) {
        all.setCount(ctx.state().journal.size());
        warnings.setCount(ctx.state().journal.stream().filter(e -> e.level() != EventLevel.INFO).count());
        critical.setCount(ctx.state().journal.stream().filter(e -> e.level() == EventLevel.CRITICAL).count());
    }

    // ------------------------------------------------------------------ services

    private void renderServices() {
        services.getChildren().clear();
        SystemStatus status = ctx.state().system.get();
        if (status == null) {
            services.getChildren().add(Ui.body(0, Ui.label("Waiting for the first health report...", "text-muted")));
            return;
        }
        HBox header = new HBox(12, Ui.width(Ui.overline("Service"), 230), Ui.width(Ui.overline("Status"), 120),
                Ui.width(Ui.overline("Probe"), 70), Ui.width(Ui.overline("Endpoint"), 250), Ui.grow(Ui.overline("Detail")));
        header.getStyleClass().add("list-header");
        services.getChildren().add(header);
        for (int k = 0; k < status.services().size(); k++) {
            ServiceHealth s = status.services().get(k);
            Label endpoint = Ui.code(s.endpoint() == null ? "–" : s.endpoint(), "text-xsmall");
            endpoint.setMinWidth(0);
            Label detail = Ui.wrapped(s.detail() == null ? "" : s.detail(), "text-secondary", "text-small");
            HBox row = new HBox(12,
                    Ui.width(Ui.col(2, Ui.label(s.name(), "text-strong", "text-small"), Ui.label(s.technology(), "text-muted",
                            "text-xsmall")), 230),
                    Ui.width(new HBox(Ui.healthStatus(s.state())), 120),
                    Ui.width(Ui.label(s.latencyMillis() == null ? "–" : Ui.number(s.latencyMillis(), 1) + " ms", "mono",
                            "text-small"), 70),
                    Ui.width(new HBox(endpoint), 250),
                    Ui.grow(Ui.col(2, detail, Ui.label("Since " + Ui.timeSeconds(s.since()) + " · checked "
                            + Ui.ago(s.checkedAt()), "text-muted", "text-xsmall"))));
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("list-row");
            if (k == status.services().size() - 1) {
                row.getStyleClass().add("last");
            }
            services.getChildren().add(row);
        }
    }

    private void renderTraffic() {
        SystemStatus status = ctx.state().system.get();
        if (status == null) {
            traffic.getChildren().clear();
            return;
        }
        Map<String, Long> c = status.counters();
        Ui.fillStrip(traffic,
                counter("RMI calls", c.get("rmi.calls"), c.get("rmi.rejected") + " rejected"),
                counter("JMS events", c.get("jms.published"), c.get("jms.dropped") + " dropped"),
                counter("Dispatch orders", c.get("jms.dispatchOrders"), "JMS queue"),
                counter("Field reports", c.get("jms.reportsConsumed"), "transacted JMS queue"),
                counter("CORBA calls", c.get("corba.calls"), c.get("corba.failures") + " failed"),
                counter("UDP heartbeats", c.get("udp.accepted"), c.get("udp.rejected") + " rejected"),
                Ui.figure("Operators", String.valueOf(status.operatorsOnline()), null,
                        "server up " + uptime(status.serverStartedAt()), null));
    }

    private static VBox counter(String label, Long value, String note) {
        return Ui.figure(label, value == null ? "–" : String.format(Locale.ENGLISH, "%,d", value), null, note, null);
    }

    private static String uptime(Instant startedAt) {
        Duration d = Duration.between(startedAt, Instant.now());
        return d.toHours() > 0 ? d.toHours() + " h " + d.toMinutesPart() + " min" : d.toMinutes() + " min";
    }

    // ------------------------------------------------------------------ UDP telemetry

    private void configureLinks() {
        links.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        links.getColumns().add(Ui.column("Unit", 72, l -> Ui.code(l.teamCode(), "text-strong")));
        links.getColumns().add(Ui.column("Radio", 116, l -> Ui.status(Ui.linkTone(l.link()), Ui.linkText(l.link()))));
        links.getColumns().add(Ui.column("Last seen", 88, l -> Ui.label(Ui.ago(l.lastSeen()), "text-small")));
        links.getColumns().add(Ui.column("Sequence", 80, l -> Ui.label(String.valueOf(l.lastSequence()), "mono",
                "text-small")));
        links.getColumns().add(Ui.column("Received / lost", 128, l -> {
            Label value = Ui.label(l.packetsReceived() + " / " + l.packetsMissed() + "  (" + Ui.number(l.lossRate() * 100, 1)
                    + "%)", "mono", "text-small");
            if (l.packetsMissed() > 0) {
                value.getStyleClass().add("text-attention");
            }
            return value;
        }));
        links.getColumns().add(Ui.column("Unit state", 120, l -> l.reportedStatus() == null
                ? Ui.label("–", "text-muted") : Ui.teamStatus(l.reportedStatus())));
        links.getColumns().add(Ui.column("Battery", 66, l -> Ui.label(l.batteryPercent() == null ? "–"
                : l.batteryPercent() + "%", "mono", "text-small")));
        links.getColumns().add(Ui.column("Simulation", 120, this::simulationButton));
    }

    private Node simulationButton(AgentLinkDto link) {
        if (link.link() == LinkStatus.LOST) {
            Button restore = Ui.small(Ui.secondary("Restore link", MaterialDesignW.WIFI));
            restore.setOnAction(e -> Async.run(() -> {
                ctx.backend().monitoring().restoreLink(ctx.backend().token(), link.teamCode());
                return null;
            }, ok -> ctx.shell().success("Restore order sent to the simulated unit " + link.teamCode()), ctx.shell()::error));
            return restore;
        }
        Button cut = Ui.small(Ui.danger("Cut link", MaterialDesignW.WIFI_OFF));
        cut.setDisable(link.link() != LinkStatus.ONLINE);
        cut.setOnAction(e -> Dialogs.confirm(ctx, "Simulate a radio failure of " + link.teamCode() + "?",
                "SIMULATION: the field simulator stops the heartbeats of " + link.teamCode() + ". The coordination "
                        + "server must notice the silence within 8 s and alert every center. Restore the link afterwards.",
                "Cut the link", true, () -> Async.run(() -> {
                    ctx.backend().monitoring().simulateLinkFailure(ctx.backend().token(), link.teamCode(), 0);
                    return null;
                }, ok -> ctx.shell().toast(EventLevel.WARNING, "Simulation", "Radio link of " + link.teamCode()
                        + " cut. Waiting for the server to detect the silence..."), ctx.shell()::error)));
        return cut;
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
                .limit(80)
                .forEach(e -> {
                    Region bar = new Region();
                    bar.getStyleClass().addAll("level-bar", Ui.tone(e.level()).css());
                    bar.setMaxHeight(Double.MAX_VALUE);
                    VBox text = Ui.col(3, Ui.wrapped(e.message(), "text-small"),
                            Ui.row(8, Ui.label(Ui.timeSeconds(e.at()), "code-text", "text-xsmall"), Ui.tag(e.source(), "code"),
                                    Ui.label(e.type(), "text-muted", "text-xsmall"),
                                    e.centerCode() == null ? new Region() : Ui.label(e.centerCode(), "text-muted", "text-xsmall")));
                    HBox content = new HBox(Ui.grow(text));
                    content.getStyleClass().add("row-content");
                    content.setPadding(new Insets(9, 14, 9, 12));
                    HBox row = new HBox(bar, Ui.grow(content));
                    row.getStyleClass().addAll("list-row", "flush");
                    journal.getChildren().add(row);
                });
        if (journal.getChildren().isEmpty()) {
            journal.getChildren().add(Ui.empty(null, "No event for this filter", null));
        }
    }
}
