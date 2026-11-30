package com.resqnet.console.ui;

import atlantafx.base.controls.ModalPane;
import atlantafx.base.controls.Popover;
import com.resqnet.common.dto.OperatorSession;
import com.resqnet.common.dto.ServiceHealth;
import com.resqnet.common.dto.SystemStatus;
import com.resqnet.common.model.EventLevel;
import com.resqnet.common.model.HealthState;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.OperatorRole;
import com.resqnet.console.ConsoleConfig;
import com.resqnet.console.service.Backend;
import com.resqnet.console.service.ConsoleState;
import com.resqnet.console.ui.dialogs.ReportIncidentDialog;
import com.resqnet.console.ui.map.MapIcons;
import com.resqnet.console.ui.pages.AllocationPage;
import com.resqnet.console.ui.pages.CentersPage;
import com.resqnet.console.ui.pages.DashboardPage;
import com.resqnet.console.ui.pages.IncidentsPage;
import com.resqnet.console.ui.pages.MapPage;
import com.resqnet.console.ui.pages.MonitoringPage;
import com.resqnet.console.ui.pages.TeamsPage;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import javafx.animation.FadeTransition;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.beans.Observable;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.kordamp.ikonli.materialdesign2.MaterialDesignB;
import org.kordamp.ikonli.materialdesign2.MaterialDesignC;
import org.kordamp.ikonli.materialdesign2.MaterialDesignL;
import org.kordamp.ikonli.materialdesign2.MaterialDesignP;

/**
 * Application shell: sidebar navigation, top bar with live connection indicators, page host,
 * notification toasts and modal dialogs.
 */
public final class MainShell implements Shell {

    private static final PseudoClass SELECTED = PseudoClass.getPseudoClass("selected");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH);

    private final StackPane root = new StackPane();
    private final StackPane contentHost = new StackPane();
    private final ModalPane modal = new ModalPane();
    private final VBox toastHost = new VBox(10);
    private final Label pageTitle = Ui.label("", "page-title");
    private final Label pageSubtitle = Ui.label("", "page-subtitle");
    private final Map<String, Page> pages = new LinkedHashMap<>();
    private final Map<String, HBox> navItems = new LinkedHashMap<>();
    private final AppContext ctx;
    private final Runnable onLogout;
    private Page current;

    public MainShell(Backend backend, ConsoleState state, ConsoleConfig config, MapIcons mapIcons, Runnable onLogout) {
        this.ctx = new AppContext(backend, state, this, config, mapIcons);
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

    // ------------------------------------------------------------------ sidebar

    private VBox sidebar() {
        Label name = Ui.label("RESQNET", "brand-name");
        Label tagline = Ui.label("Emergency coordination", "brand-tagline");
        HBox brand = Ui.row(10, Logo.create(32), Ui.col(0, name, tagline));
        brand.getStyleClass().add("brand");

        ConsoleState state = ctx.state();
        VBox nav = new VBox(3,
                Ui.label("OPERATIONS", "nav-section"),
                navItem("overview", () -> null, state.incidents),
                navItem("map", () -> null, state.incidents),
                navItem("incidents", () -> badge(state.incidents.stream().filter(i -> i.isActive()).count(), false), state.incidents),
                navItem("teams", () -> badge(state.teams.stream().filter(t -> t.status().isDispatchable()
                        && t.link() == com.resqnet.common.model.LinkStatus.ONLINE).count(), false), state.teams),
                navItem("allocation", () -> badge(state.incidents.stream()
                        .filter(i -> i.status() == IncidentStatus.REPORTED).count(), true), state.incidents),
                Ui.label("COORDINATION", "nav-section"),
                navItem("centers", () -> badge(state.pendingAidForMe(), true), state.mutualAid),
                Ui.label("SYSTEM", "nav-section"),
                navItem("monitoring", this::systemBadge, state.system));

        VBox sidebar = new VBox(brand, nav, Ui.spacer(), operatorCard());
        sidebar.getStyleClass().add("sidebar");
        return sidebar;
    }

    private Label badge(long count, boolean alert) {
        if (count == 0) {
            return null;
        }
        Label badge = Ui.label(String.valueOf(count), "nav-badge");
        if (alert) {
            badge.getStyleClass().add("alert");
        }
        return badge;
    }

    private Label systemBadge() {
        SystemStatus status = ctx.state().system.get();
        if (status == null) {
            return null;
        }
        long problems = status.services().stream().filter(s -> s.state() != HealthState.UP).count();
        return problems == 0 ? null : badge(problems, true);
    }

    private HBox navItem(String pageId, Supplier<Label> badge, Observable trigger) {
        Page page = pages.get(pageId);
        HBox item = new HBox(9, Ui.icon(page.icon(), 18), Ui.label(page.title()), Ui.spacer());
        item.getStyleClass().add("nav-item");
        item.setAlignment(Pos.CENTER_LEFT);
        Runnable refreshBadge = () -> {
            if (item.getChildren().size() > 3) {
                item.getChildren().remove(3);
            }
            Label b = badge.get();
            if (b != null) {
                item.getChildren().add(b);
            }
        };
        trigger.addListener(o -> refreshBadge.run());
        refreshBadge.run();
        item.setOnMouseClicked(e -> navigate(pageId));
        navItems.put(pageId, item);
        return item;
    }

    private HBox operatorCard() {
        OperatorSession s = ctx.backend().session();
        StackPane avatar = new StackPane(Ui.label(Ui.initials(s.displayName())));
        avatar.getStyleClass().add("avatar");
        String role = s.role() == OperatorRole.SUPERVISOR ? "Supervisor" : "Dispatcher";
        VBox who = Ui.col(1, Ui.label(s.displayName(), "operator-name"),
                Ui.label(role + " · " + s.center().code(), "operator-meta"));
        Button logout = new Button(null, Ui.icon(MaterialDesignL.LOGOUT, 17));
        logout.getStyleClass().add("icon-button");
        Ui.tip(logout, "Sign out");
        logout.setOnAction(e -> onLogout.run());
        HBox card = Ui.row(10, avatar, Ui.grow(who), logout);
        card.getStyleClass().add("operator-card");
        return card;
    }

    // ------------------------------------------------------------------ top bar

    private HBox topBar() {
        ConsoleState state = ctx.state();
        HBox rmi = statusChip("RMI");
        HBox jms = statusChip("JMS live");
        HBox corba = statusChip("CORBA engine");
        Runnable refresh = () -> {
            setChip(rmi, state.serverReachable.get() ? "online" : "lost",
                    state.serverReachable.get() ? "Coordination server reachable (" + ctx.backend().endpoint() + ")"
                            : "Coordination server unreachable");
            setChip(jms, state.liveFeedUp.get() ? "online" : "degraded",
                    state.liveFeedUp.get() ? "Live events flowing from the JMS broker" : "Waiting for live events");
            ServiceHealth engine = engineHealth(state.system.get());
            setChip(corba, engine == null ? "unknown" : Ui.healthVariant(engine.state()),
                    engine == null ? "Decision engine status unknown" : "Python decision engine: " + engine.state()
                            + (engine.latencyMillis() == null ? "" : " (" + engine.latencyMillis() + " ms)"));
        };
        state.serverReachable.addListener(o -> refresh.run());
        state.liveFeedUp.addListener(o -> refresh.run());
        state.system.addListener(o -> refresh.run());
        refresh.run();

        Label clock = Ui.label("", "clock");
        Label day = Ui.label("", "clock-date");
        Timeline tick = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            clock.setText(CLOCK.format(LocalDateTime.now()));
            day.setText(DAY.format(LocalDateTime.now()));
        }));
        tick.setCycleCount(Timeline.INDEFINITE);
        tick.play();
        clock.setText(CLOCK.format(LocalDateTime.now()));
        day.setText(DAY.format(LocalDateTime.now()));
        VBox time = new VBox(0, clock, day);
        time.setAlignment(Pos.CENTER_RIGHT);

        Button report = Ui.button("Report emergency", MaterialDesignP.PLUS, "btn-emergency");
        report.setOnAction(e -> ReportIncidentDialog.open(ctx));

        VBox titles = Ui.col(2, pageTitle, pageSubtitle);
        titles.setMinWidth(0); // long subtitles get an ellipsis, the live indicators never do
        HBox.setHgrow(titles, javafx.scene.layout.Priority.ALWAYS);
        Ui.fixed(time);
        HBox bar = Ui.row(12, titles, rmi, jms, corba, time, Ui.fixed(notificationsButton()), report);
        bar.getStyleClass().add("topbar");
        return bar;
    }

    private static ServiceHealth engineHealth(SystemStatus status) {
        if (status == null) {
            return null;
        }
        return status.services().stream().filter(s -> s.id().equals("decision-engine")).findFirst().orElse(null);
    }

    private static HBox statusChip(String text) {
        HBox chip = Ui.row(6, Ui.dot("unknown"), Ui.label(text));
        chip.getStyleClass().add("status-chip");
        return Ui.fixed(chip);
    }

    private static void setChip(HBox chip, String variant, String tooltip) {
        chip.getChildren().set(0, Ui.dot(variant));
        Ui.tip(chip, tooltip);
    }

    private StackPane notificationsButton() {
        Button bell = new Button(null, Ui.icon(MaterialDesignB.BELL_OUTLINE, 18));
        bell.getStyleClass().add("icon-button");
        StackPane counter = new StackPane(new Label());
        counter.getStyleClass().add("counter-dot");
        counter.setMouseTransparent(true);
        counter.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE); // a badge, not a cover over the bell
        StackPane.setAlignment(counter, Pos.TOP_RIGHT);
        StackPane.setMargin(counter, new Insets(-5, -5, 0, 0));
        StackPane box = new StackPane(bell, counter);
        int[] seen = {0};
        Runnable update = () -> {
            int unread = ctx.state().notices.size() - seen[0];
            counter.setVisible(unread > 0);
            ((Label) counter.getChildren().get(0)).setText(String.valueOf(Math.min(unread, 99)));
        };
        ctx.state().notices.addListener((javafx.collections.ListChangeListener<ConsoleState.Notice>) c -> update.run());
        update.run();
        bell.setOnAction(e -> {
            seen[0] = ctx.state().notices.size();
            update.run();
            showNotifications(bell);
        });
        return box;
    }

    private void showNotifications(Node anchor) {
        VBox list = new VBox(0);
        list.setPadding(new Insets(4));
        if (ctx.state().notices.isEmpty()) {
            list.getChildren().add(Ui.emptyState(MaterialDesignB.BELL_CHECK_OUTLINE, "No notifications",
                    "Warnings and critical alerts received over JMS appear here."));
        }
        ctx.state().notices.stream().limit(30).forEach(n -> {
            HBox item = Ui.row(10, Ui.toneIcon(Icons.level(n.level()), Ui.levelTone(n.level()), 15, "feed-icon"),
                    Ui.grow(Ui.col(2, Ui.label(n.title(), "text-strong", "text-primary"),
                            wrap(Ui.label(n.message(), "feed-text")),
                            Ui.label(Ui.timeSeconds(n.at()), "feed-meta"))));
            item.getStyleClass().add("feed-item");
            item.setOnMouseClicked(e -> navigate(n.target(), n.refCode()));
            list.getChildren().add(item);
        });
        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.setPrefSize(380, 420);
        Popover popover = new Popover(scroll);
        popover.setTitle("Notifications");
        popover.setArrowLocation(Popover.ArrowLocation.TOP_RIGHT);
        popover.show(anchor);
    }

    private static Label wrap(Label label) {
        label.setWrapText(true);
        label.setMaxWidth(300);
        return label;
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
        pageSubtitle.setText(page.subtitle());
        Node view = page.view();
        if (changed) {
            contentHost.getChildren().setAll(view);
            FadeTransition fade = new FadeTransition(Duration.millis(160), view);
            fade.setFromValue(0.4);
            fade.setToValue(1);
            fade.play();
        }
        page.onShow(argument);
    }

    @Override
    public void toast(EventLevel level, String title, String message) {
        String tone = Ui.levelTone(level);
        Button close = new Button(null, Ui.icon(MaterialDesignC.CLOSE, 14));
        close.getStyleClass().addAll("icon-button");
        close.setPadding(new Insets(3));
        Label text = Ui.label(message, "toast-text");
        text.setMaxWidth(320);
        HBox toast = Ui.row(12, Ui.toneIcon(Icons.level(level), tone, 16, "feed-icon"),
                Ui.grow(Ui.col(3, Ui.label(title, "toast-title"), text)), close);
        toast.setAlignment(Pos.TOP_LEFT);
        toast.getStyleClass().add("toast");
        if (level == EventLevel.CRITICAL) {
            toast.getStyleClass().add("critical");
        } else if (level == EventLevel.WARNING) {
            toast.getStyleClass().add("warning");
        } else if ("Done".equals(title)) {
            toast.getStyleClass().add("success");
        }
        toast.setMaxWidth(420);
        toast.setPrefWidth(420);
        close.setOnAction(e -> toastHost.getChildren().remove(toast));
        toastHost.getChildren().add(toast);
        if (toastHost.getChildren().size() > 4) {
            toastHost.getChildren().remove(0);
        }
        FadeTransition in = new FadeTransition(Duration.millis(220), toast);
        in.setFromValue(0);
        in.setToValue(1);
        in.play();
        PauseTransition stay = new PauseTransition(Duration.seconds(level == EventLevel.CRITICAL ? 10 : 6));
        stay.setOnFinished(e -> {
            FadeTransition out = new FadeTransition(Duration.millis(300), toast);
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
