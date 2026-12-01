package com.resqnet.console.ui;

import atlantafx.base.controls.ModalPane;
import atlantafx.base.controls.Popover;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.OperatorSession;
import com.resqnet.common.dto.ServiceHealth;
import com.resqnet.common.dto.SystemStatus;
import com.resqnet.common.model.EventLevel;
import com.resqnet.common.model.HealthState;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.OperatorRole;
import com.resqnet.console.ConsoleConfig;
import com.resqnet.console.service.Backend;
import com.resqnet.console.service.ConsoleState;
import com.resqnet.console.ui.Ui.Tone;
import com.resqnet.console.ui.dialogs.ReportIncidentDialog;
import com.resqnet.console.ui.map.MapIcons;
import com.resqnet.console.ui.map.OperationalMap;
import com.resqnet.console.ui.pages.AllocationPage;
import com.resqnet.console.ui.pages.CentersPage;
import com.resqnet.console.ui.pages.DashboardPage;
import com.resqnet.console.ui.pages.IncidentsPage;
import com.resqnet.console.ui.pages.MapPage;
import com.resqnet.console.ui.pages.MonitoringPage;
import com.resqnet.console.ui.pages.TeamsPage;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import javafx.animation.FadeTransition;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.beans.Observable;
import javafx.collections.ListChangeListener;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.kordamp.ikonli.materialdesign2.MaterialDesignB;
import org.kordamp.ikonli.materialdesign2.MaterialDesignC;
import org.kordamp.ikonli.materialdesign2.MaterialDesignL;
import org.kordamp.ikonli.materialdesign2.MaterialDesignP;

/**
 * Application shell: navigation rail, top bar (page heading, plain-language system status, clock,
 * notifications, incident reporting), page host, notifications and modal dialogs.
 */
public final class MainShell implements Shell {

    private static final PseudoClass SELECTED = PseudoClass.getPseudoClass("selected");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH);

    private final StackPane root = new StackPane();
    private final StackPane contentHost = new StackPane();
    private final ModalPane modal = new ModalPane();
    private final VBox toastHost = new VBox(8);
    private final Label pageTitle = Ui.label("", "page-title");
    private final Label pageDescription = Ui.label("", "page-description");
    private final Map<String, Page> pages = new LinkedHashMap<>();
    private final Map<String, HBox> navItems = new LinkedHashMap<>();
    private final AppContext ctx;
    private final Runnable onLogout;
    private Page current;

    public MainShell(Backend backend, ConsoleState state, ConsoleConfig config, MapIcons mapIcons, Runnable onLogout) {
        OperationalMap map = new OperationalMap(state, mapIcons, config.offlineMap());
        this.ctx = new AppContext(backend, state, this, config, mapIcons, map);
        this.onLogout = onLogout;
        register(new DashboardPage(ctx));
        register(new MapPage(ctx));
        register(new IncidentsPage(ctx));
        register(new TeamsPage(ctx));
        register(new AllocationPage(ctx));
        register(new CentersPage(ctx));
        register(new MonitoringPage(ctx));

        BorderPane main = new BorderPane();
        main.setTop(topBar());
        main.setCenter(contentHost);
        BorderPane layout = new BorderPane();
        layout.setLeft(sidebar());
        layout.setCenter(main);
        layout.getStyleClass().add("app-shell");

        toastHost.setAlignment(Pos.BOTTOM_RIGHT);
        toastHost.setPickOnBounds(false);
        toastHost.setPadding(new Insets(0, 24, 24, 0));
        toastHost.setMaxWidth(Region.USE_PREF_SIZE);
        StackPane.setAlignment(toastHost, Pos.BOTTOM_RIGHT);
        modal.setAlignment(Pos.CENTER);

        root.getChildren().addAll(layout, toastHost, modal);
        state.onNotice(n -> toast(n.level(), n.title(), n.message()));
        navigate("overview");
    }

    public Parent root() {
        return root;
    }

    /** Content of the current page (used by the documentation screenshot tour). */
    public Node currentContent() {
        return contentHost.getChildren().isEmpty() ? null : contentHost.getChildren().get(0);
    }

    private void register(Page page) {
        pages.put(page.id(), page);
    }

    // ------------------------------------------------------------------ navigation rail

    private VBox sidebar() {
        OperatorSession session = ctx.backend().session();
        Label center = Ui.wrapped(session.center().name(), "brand-center");
        center.setMaxWidth(150);
        HBox brand = new HBox(11, Logo.create(26, true), Ui.col(2, Ui.label("RESQNET", "brand-name"), center));
        brand.setAlignment(Pos.TOP_LEFT);
        brand.getStyleClass().add("brand");

        ConsoleState state = ctx.state();
        String me = session.center().code();
        VBox nav = new VBox(2,
                group("Operations"),
                navItem("overview", null, null),
                navItem("map", null, null),
                navItem("incidents", () -> count(state.incidents.stream().filter(IncidentDto::isActive).count(), null),
                        state.incidents),
                navItem("teams", () -> count(state.teams.stream().filter(t -> t.link() == LinkStatus.LOST).count(),
                        "critical"), state.teams),
                navItem("allocation", () -> count(state.incidents.stream().filter(i -> i.status() == IncidentStatus.REPORTED
                        && i.centerCode().equals(me)).count(), "attention"), state.incidents),
                group("Coordination"),
                navItem("centers", () -> count(state.pendingAidForMe(), "attention"), state.mutualAid),
                group("System"),
                navItem("monitoring", this::systemCount, state.system));

        VBox sidebar = new VBox(brand, nav, Ui.spacer(), operator(session));
        sidebar.getStyleClass().add("sidebar");
        return sidebar;
    }

    private static Label group(String title) {
        return Ui.label(title.toUpperCase(Locale.ENGLISH), "nav-group");
    }

    /** Navigation count: plain number, or a coloured pill when it asks for an action. */
    private static Label count(long value, String meaning) {
        if (value == 0) {
            return null;
        }
        Label count = Ui.label(String.valueOf(value), "nav-count");
        if (meaning != null) {
            count.getStyleClass().add(meaning);
        }
        return Ui.fixed(count);
    }

    private Label systemCount() {
        SystemStatus status = ctx.state().system.get();
        if (status == null) {
            return null;
        }
        long down = status.services().stream().filter(s -> s.state() == HealthState.DOWN).count();
        long degraded = status.services().stream().filter(s -> s.state() == HealthState.DEGRADED).count();
        return down > 0 ? count(down + degraded, "critical") : count(degraded, "attention");
    }

    private HBox navItem(String pageId, Supplier<Label> badge, Observable trigger) {
        Page page = pages.get(pageId);
        HBox item = new HBox(10, Ui.icon(page.icon(), 17), Ui.label(page.navLabel()), Ui.spacer());
        item.getStyleClass().add("nav-item");
        item.setAlignment(Pos.CENTER_LEFT);
        if (badge != null) {
            Runnable refresh = () -> {
                if (item.getChildren().size() > 3) {
                    item.getChildren().remove(3);
                }
                Label b = badge.get();
                if (b != null) {
                    item.getChildren().add(b);
                }
            };
            trigger.addListener(o -> refresh.run());
            refresh.run();
        }
        item.setOnMouseClicked(e -> navigate(pageId));
        navItems.put(pageId, item);
        return item;
    }

    private VBox operator(OperatorSession session) {
        String role = session.role() == OperatorRole.SUPERVISOR ? "Supervisor" : "Dispatcher";
        Button signOut = new Button("Sign out", Ui.icon(MaterialDesignL.LOGOUT, 15));
        signOut.getStyleClass().add("nav-button");
        signOut.setOnAction(e -> onLogout.run());
        VBox.setMargin(signOut, new Insets(8, 0, 0, -8));
        VBox box = new VBox(Ui.label(session.displayName(), "operator-name"),
                Ui.label(role + " · " + session.center().code(), "operator-meta"), signOut);
        box.getStyleClass().add("operator");
        return box;
    }

    // ------------------------------------------------------------------ top bar

    private HBox topBar() {
        VBox heading = Ui.col(2, pageTitle, pageDescription);
        heading.setMinWidth(0);
        HBox.setHgrow(heading, Priority.ALWAYS);

        Region divider = new Region();
        divider.getStyleClass().add("topbar-divider");
        Button report = Ui.primary("Report incident", MaterialDesignP.PLUS);
        report.setOnAction(e -> openReportDialog());

        HBox bar = new HBox(14, heading, systemStatus(), divider, clock(), notificationsButton(), report);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("topbar");
        return bar;
    }

    private VBox clock() {
        Label time = Ui.label(CLOCK.format(LocalDateTime.now()), "clock");
        Label day = Ui.label(DAY.format(LocalDateTime.now()), "clock-date");
        Timeline tick = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            time.setText(CLOCK.format(LocalDateTime.now()));
            day.setText(DAY.format(LocalDateTime.now()));
        }));
        tick.setCycleCount(Timeline.INDEFINITE);
        tick.play();
        VBox box = new VBox(0, time, day);
        box.setAlignment(Pos.CENTER_RIGHT);
        return Ui.fixed(box);
    }

    /** Operational consequence of the technical state, e.g. "Recommendations unavailable" rather than "CORBA down". */
    private record Assessment(Tone tone, String headline, String details) {
    }

    private HBox systemStatus() {
        ConsoleState state = ctx.state();
        HBox box = new HBox(8);
        box.getStyleClass().add("system-status");
        box.setAlignment(Pos.CENTER_LEFT);
        Ui.fixed(box);
        Tooltip tooltip = new Tooltip();
        tooltip.setShowDelay(Duration.millis(300));
        tooltip.setWrapText(true);
        tooltip.setMaxWidth(360);
        Tooltip.install(box, tooltip);
        Runnable refresh = () -> {
            Assessment a = assess();
            Label headline = Ui.label(a.headline());
            if (a.tone() == Tone.CRITICAL) {
                headline.getStyleClass().addAll("text-critical", "text-strong");
            } else if (a.tone() == Tone.ATTENTION) {
                headline.getStyleClass().addAll("text-attention", "text-strong");
            }
            box.getChildren().setAll(Ui.dot(a.tone()), headline);
            tooltip.setText(a.details() + "\nOpen System monitoring for details.");
        };
        state.serverReachable.addListener(o -> refresh.run());
        state.liveFeedUp.addListener(o -> refresh.run());
        state.lastPulse.addListener(o -> refresh.run());
        state.system.addListener(o -> refresh.run());
        refresh.run();
        box.setOnMouseClicked(e -> navigate("monitoring"));
        return box;
    }

    private Assessment assess() {
        ConsoleState state = ctx.state();
        if (!state.serverReachable.get()) {
            return new Assessment(Tone.CRITICAL, "Server unreachable",
                    "The coordination server does not answer: the information shown may be out of date.");
        }
        List<String> details = new ArrayList<>();
        Tone tone = Tone.OK;
        String headline = "All systems operational";
        SystemStatus system = state.system.get();
        if (system != null) {
            for (ServiceHealth s : system.services()) {
                if (s.state() != HealthState.DOWN && s.state() != HealthState.DEGRADED) {
                    continue;
                }
                boolean down = s.state() == HealthState.DOWN;
                String effect = switch (s.id()) {
                    case "database" -> "Records unavailable";
                    case "messaging" -> "Live updates interrupted";
                    case "decision-engine" -> "Recommendations unavailable";
                    case "rmi" -> "Server unreachable";
                    case "telemetry" -> down ? "Unit tracking unavailable" : "Unit tracking degraded";
                    default -> s.name() + " " + Ui.healthText(s.state()).toLowerCase(Locale.ENGLISH);
                };
                details.add(effect + (s.detail() == null ? "" : ": " + s.detail()));
                Tone t = down ? Tone.CRITICAL : Tone.ATTENTION;
                if (tone == Tone.OK || (t == Tone.CRITICAL && tone != Tone.CRITICAL)) {
                    tone = t;
                    headline = effect;
                }
            }
        }
        if (state.lastPulse.get() == null) {
            if (tone == Tone.OK) {
                tone = Tone.NEUTRAL;
                headline = "Connecting to live updates";
            }
            details.add("Waiting for the first live update from the coordination server.");
        } else if (!state.liveFeedUp.get()) {
            details.add("No live update received for more than 15 s.");
            if (tone == Tone.OK) {
                tone = Tone.ATTENTION;
                headline = "Live updates delayed";
            }
        }
        if (details.size() > 1 && tone != Tone.OK && tone != Tone.NEUTRAL) {
            headline = headline + " (+" + (details.size() - 1) + ")";
        }
        return new Assessment(tone, headline, details.isEmpty()
                ? "Every service of the coordination platform is operating normally." : String.join("\n", details));
    }

    private StackPane notificationsButton() {
        Button bell = Ui.iconButton(MaterialDesignB.BELL_OUTLINE, "Notifications");
        StackPane counter = new StackPane(new Label());
        counter.getStyleClass().add("counter-badge");
        counter.setMouseTransparent(true);
        counter.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        StackPane.setAlignment(counter, Pos.TOP_RIGHT);
        StackPane.setMargin(counter, new Insets(-3, -4, 0, 0));
        StackPane box = new StackPane(bell, counter);
        int[] seen = {0};
        Runnable update = () -> {
            int unread = ctx.state().notices.size() - seen[0];
            counter.setVisible(unread > 0);
            ((Label) counter.getChildren().get(0)).setText(String.valueOf(Math.min(unread, 99)));
        };
        ctx.state().notices.addListener((ListChangeListener<ConsoleState.Notice>) c -> update.run());
        update.run();
        bell.setOnAction(e -> {
            seen[0] = ctx.state().notices.size();
            update.run();
            showNotifications(bell);
        });
        return Ui.fixed(box);
    }

    private void showNotifications(Node anchor) {
        VBox list = new VBox(0);
        if (ctx.state().notices.isEmpty()) {
            list.getChildren().add(Ui.empty(MaterialDesignB.BELL_CHECK_OUTLINE, "No notifications",
                    "Critical alerts, warnings and requests from other centers appear here."));
        }
        Popover popover = new Popover();
        ctx.state().notices.stream().limit(30).forEach(n -> {
            Region bar = new Region();
            bar.getStyleClass().addAll("level-bar", Ui.tone(n.level()).css());
            bar.setMaxHeight(Double.MAX_VALUE);
            Label message = Ui.wrapped(n.message(), "text-secondary", "text-small");
            message.setMaxWidth(300);
            VBox text = Ui.col(2, Ui.label(n.title(), "text-strong"), message,
                    Ui.label(Ui.timeSeconds(n.at()), "code-text", "text-xsmall"));
            HBox item = new HBox(10, bar, Ui.grow(text));
            item.getStyleClass().add("notification");
            item.setOnMouseClicked(e -> {
                popover.hide();
                navigate(n.target(), n.refCode());
            });
            list.getChildren().add(item);
        });
        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.setPrefSize(380, Math.min(440, Math.max(140, list.getChildren().size() * 74)));
        popover.setContentNode(scroll);
        popover.setTitle("Notifications");
        popover.setArrowLocation(Popover.ArrowLocation.TOP_RIGHT);
        popover.show(anchor);
    }

    /** Opens the incident report form (top bar action; also used by the screenshot tour). */
    public void openReportDialog() {
        ReportIncidentDialog.open(ctx);
    }

    // ------------------------------------------------------------------ Shell

    @Override
    public void navigate(String pageId, Object argument) {
        Page page = pages.get(pageId);
        if (page == null) {
            return;
        }
        if (current != null && current != page) {
            current.onHide();
        }
        boolean changed = current != page;
        current = page;
        navItems.forEach((id, item) -> item.pseudoClassStateChanged(SELECTED, id.equals(pageId)));
        pageTitle.setText(page.title());
        pageDescription.setText(page.subtitle());
        if (changed) {
            contentHost.getChildren().setAll(page.view());
        }
        page.onShow(argument);
    }

    @Override
    public void toast(EventLevel level, String title, String message) {
        Button close = Ui.iconButton(MaterialDesignC.CLOSE, null);
        ((org.kordamp.ikonli.javafx.FontIcon) close.getGraphic()).setIconSize(14);
        close.setPadding(new Insets(3));
        close.setMinSize(22, 22);
        Label text = Ui.wrapped(message, "toast-text");
        text.setMaxWidth(330);
        HBox toast = new HBox(10, Ui.grow(Ui.col(3, Ui.label(title, "toast-title"), text)), close);
        toast.setAlignment(Pos.TOP_LEFT);
        toast.getStyleClass().add("toast");
        if (level == EventLevel.CRITICAL) {
            toast.getStyleClass().add("critical");
        } else if (level == EventLevel.WARNING) {
            toast.getStyleClass().add("attention");
        } else if ("Done".equals(title)) {
            toast.getStyleClass().add("ok");
        }
        toast.setMaxWidth(400);
        toast.setPrefWidth(400);
        close.setOnAction(e -> toastHost.getChildren().remove(toast));
        toastHost.getChildren().add(toast);
        if (toastHost.getChildren().size() > 4) {
            toastHost.getChildren().remove(0);
        }
        PauseTransition stay = new PauseTransition(Duration.seconds(level == EventLevel.CRITICAL ? 10 : 6));
        stay.setOnFinished(e -> {
            FadeTransition out = new FadeTransition(Duration.millis(250), toast);
            out.setToValue(0);
            out.setOnFinished(x -> toastHost.getChildren().remove(toast));
            out.play();
        });
        stay.play();
    }

    @Override
    public void showDialog(Node content) {
        modal.show(content);
    }

    @Override
    public void closeDialog() {
        modal.hide(true);
    }
}
