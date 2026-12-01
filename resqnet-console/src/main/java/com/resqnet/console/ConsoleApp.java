package com.resqnet.console;

import atlantafx.base.theme.PrimerLight;
import com.resqnet.common.dto.OperatorSession;
import com.resqnet.common.model.EventLevel;
import com.resqnet.console.service.Async;
import com.resqnet.console.service.Backend;
import com.resqnet.console.service.ConsoleState;
import com.resqnet.console.service.LiveFeed;
import com.resqnet.console.ui.LoginView;
import com.resqnet.console.ui.Logo;
import com.resqnet.console.ui.MainShell;
import com.resqnet.console.ui.map.MapIcons;
import java.io.InputStream;
import java.util.Locale;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.text.Font;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** JavaFX operator console of RESQNET. */
public final class ConsoleApp extends Application {

    private static final Logger log = LoggerFactory.getLogger(ConsoleApp.class);
    private static final String[] FONTS = {"Inter-Regular", "Inter-Medium", "Inter-SemiBold", "Inter-Bold", "JetBrainsMono-Medium"};

    private Scene scene;
    private ConsoleConfig config;
    private Backend backend;
    private MapIcons mapIcons;
    private ConsoleState state;
    private LiveFeed feed;
    private MainShell shell;

    @Override
    public void start(Stage stage) {
        Locale.setDefault(Locale.ENGLISH);
        loadFonts();
        Application.setUserAgentStylesheet(new PrimerLight().getUserAgentStylesheet());
        config = ConsoleConfig.load();
        backend = new Backend(config.rmiHost(), config.rmiPort());
        mapIcons = MapIcons.render();

        LoginView login = new LoginView(backend, this::onLogin);
        scene = new Scene(login, 1440, 900);
        scene.getStylesheets().add(ConsoleApp.class.getResource("/com/resqnet/console/css/resqnet.css").toExternalForm());
        stage.setTitle("RESQNET · Operator console");
        stage.getIcons().add(Logo.image(64));
        stage.setMinWidth(1200);
        stage.setMinHeight(760);
        stage.setScene(scene);
        stage.show();

        String autoLogin = System.getProperty("resqnet.autologin");
        String screenshots = System.getProperty("resqnet.screenshots");
        if (autoLogin != null && screenshots != null) {
            // documentation tour: capture the sign-in screen first
            javafx.animation.PauseTransition wait = new javafx.animation.PauseTransition(javafx.util.Duration.seconds(2.5));
            wait.setOnFinished(e -> ScreenshotTour.captureLogin(scene, java.nio.file.Path.of(screenshots),
                    ScreenshotTour.sizes(), 0, () -> login.autoLogin(autoLogin)));
            wait.play();
        } else if (autoLogin != null) {
            login.autoLogin(autoLogin);
        }
    }

    private void onLogin(OperatorSession session) {
        log.info("Signed in as {}", session);
        state = new ConsoleState(backend);
        feed = new LiveFeed(config.jmsUrl(), config.jmsUser(), config.jmsPassword());
        shell = new MainShell(backend, state, config, mapIcons, this::logout);
        scene.setRoot(shell.root());
        // JNDI lookups and the JMS connection may block: never on the FX thread.
        // Subscribe-then-snapshot: topic subscriptions are not durable, so a second snapshot is taken once the
        // subscription is live; anything published before it is in the snapshot, anything after is delivered.
        Async.run(() -> {
            feed.start(session.center().code(), state::onLiveEvent);
            return null;
        }, ok -> {
            log.info("Live feed connected");
            state.loadAll();
        }, message -> shell.toast(EventLevel.WARNING, "Live updates unavailable",
                "The live update service cannot be reached (" + message + "). The information is refreshed every 30 s."));
        state.loadAll(); // immediate first paint
        state.startSync();
        String screenshots = System.getProperty("resqnet.screenshots");
        if (screenshots != null) {
            new ScreenshotTour(scene, shell, state, java.nio.file.Path.of(screenshots)).start();
        }
    }

    private void logout() {
        if (state != null) {
            state.stopSync();
        }
        if (feed != null) {
            feed.close();
        }
        backend.logout();
        scene.setRoot(new LoginView(backend, this::onLogin));
    }

    private static void loadFonts() {
        for (String name : FONTS) {
            try (InputStream in = ConsoleApp.class.getResourceAsStream("/com/resqnet/console/fonts/" + name + ".ttf")) {
                Font font = Font.loadFont(in, 13);
                log.debug("Loaded font {} ({})", font == null ? name : font.getName(), font == null ? "failed" : font.getFamily());
            } catch (Exception e) {
                log.warn("Font {} not loaded: {}", name, e.getMessage());
            }
        }
    }

    @Override
    public void stop() {
        if (state != null) {
            state.stopSync();
        }
        if (feed != null) {
            feed.close();
        }
        if (backend != null) {
            backend.logout();
        }
        System.exit(0);
    }
}
