package com.resqnet.console.ui;

import atlantafx.base.controls.CustomTextField;
import atlantafx.base.controls.PasswordTextField;
import com.resqnet.common.dto.OperatorSession;
import com.resqnet.console.service.Async;
import com.resqnet.console.service.Backend;
import java.io.InputStream;
import java.util.function.Consumer;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.materialdesign2.MaterialDesignA;
import org.kordamp.ikonli.materialdesign2.MaterialDesignL;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sign-in screen. Left: what RESQNET is, illustrated by one supplied photograph (assets/images, see
 * docs/DESIGN_ASSET_INVENTORY.md). Right: connection check (RMI through JNDI), credentials and the
 * demonstration accounts.
 */
public final class LoginView extends HBox {

    private static final Logger log = LoggerFactory.getLogger(LoginView.class);
    private static final String DEMO_PASSWORD = "resqnet2026";
    /** Copied unchanged from assets/images by the build (resqnet-console/pom.xml). */
    private static final String PHOTO = "/com/resqnet/console/images/emergency_operations.png";
    private static final double PHOTO_MAX_WIDTH = 640;

    private final Backend backend;
    private final Consumer<OperatorSession> onLogin;
    private final CustomTextField username = new CustomTextField();
    private final PasswordTextField password = new PasswordTextField();
    private final Label error = Ui.wrapped("", "form-error");
    private final HBox serverStatus = new HBox(8);
    private final Button signIn = Ui.primary("Sign in", null);

    public LoginView(Backend backend, Consumer<OperatorSession> onLogin) {
        this.backend = backend;
        this.onLogin = onLogin;
        getStyleClass().add("login-root");
        VBox intro = intro();
        HBox.setHgrow(intro, Priority.ALWAYS);
        getChildren().addAll(intro, panel());
        checkServer();
    }

    // ------------------------------------------------------------------ introduction

    private VBox intro() {
        HBox brand = Ui.row(10, Logo.create(26, false), Ui.label("RESQNET", "login-brand"));
        Label headline = Ui.wrapped("Emergency coordination for Greater Tunis", "login-headline");
        headline.setMaxWidth(620);
        Label lede = Ui.wrapped("RESQNET connects the civil protection coordination centers of Tunis, Ariana and "
                + "Ben Arous with their rescue teams in the field. Incidents, dispatch decisions and the position of "
                + "every unit are shared in real time.", "login-lede");
        lede.setMaxWidth(580);

        VBox intro = new VBox(brand, Ui.spacer(), Ui.col(12, headline, lede), photoBlock(), Ui.spacer());
        intro.getStyleClass().add("login-intro");
        VBox.setMargin(intro.getChildren().get(3), new Insets(28, 0, 0, 0));
        return intro;
    }

    /** The supplied photograph at its natural aspect ratio (never cropped or stretched), with a caption. */
    private Node photoBlock() {
        Image image = loadPhoto();
        if (image == null) {
            // Professional fallback: no invented imagery, the three centers are listed instead.
            VBox centers = Ui.col(6, Ui.overline("Coordination centers"),
                    Ui.label("Tunis Central  ·  Ariana North  ·  Ben Arous South", "text-secondary"));
            return centers;
        }
        ImageView view = new ImageView(image);
        view.setPreserveRatio(true);
        view.setSmooth(true);
        StackPane frame = new StackPane(view);
        frame.getStyleClass().add("photo-frame");
        frame.setMaxWidth(Region.USE_PREF_SIZE);
        frame.setMaxHeight(Region.USE_PREF_SIZE);
        StackPane.setAlignment(view, Pos.TOP_LEFT);
        Label caption = Ui.wrapped("Fire and medical crews working together at a road traffic collision.", "caption");
        VBox block = new VBox(8, frame, caption);
        block.setAlignment(Pos.TOP_LEFT);
        // Scale with the window: as wide as the column allows (max 640 px) while leaving room for the text.
        Runnable fit = () -> {
            Region column = (Region) block.getParent();
            if (column == null) {
                return;
            }
            double ratio = image.getWidth() / image.getHeight();
            double byWidth = column.getWidth() - 112;
            double byHeight = (column.getHeight() - 360) * ratio;
            double width = Math.max(260, Math.min(PHOTO_MAX_WIDTH, Math.min(byWidth, byHeight)));
            view.setFitWidth(width);
            caption.setMaxWidth(width);
        };
        block.parentProperty().addListener((o, a, parent) -> {
            if (parent instanceof Region region) {
                region.widthProperty().addListener((x, y, z) -> fit.run());
                region.heightProperty().addListener((x, y, z) -> fit.run());
                fit.run();
            }
        });
        view.setFitWidth(PHOTO_MAX_WIDTH);
        return block;
    }

    private static Image loadPhoto() {
        try (InputStream in = LoginView.class.getResourceAsStream(PHOTO)) {
            if (in == null) {
                log.warn("Sign-in photograph {} not found: typographic fallback used", PHOTO);
                return null;
            }
            Image image = new Image(in);
            return image.isError() ? null : image;
        } catch (Exception e) {
            log.warn("Sign-in photograph not loaded: {}", e.getMessage());
            return null;
        }
    }

    // ------------------------------------------------------------------ sign-in panel

    private VBox panel() {
        Label title = Ui.label("Sign in", "login-title");
        Label subtitle = Ui.wrapped("Use the operator account of your coordination center.", "text-secondary");

        username.setPromptText("e.g. tunis.dispatch");
        username.setLeft(Ui.icon(MaterialDesignA.ACCOUNT_OUTLINE, 16, "icon-muted"));
        password.setPromptText("Password");
        password.setLeft(Ui.icon(MaterialDesignL.LOCK_OUTLINE, 16, "icon-muted"));
        password.setOnAction(e -> signIn());
        username.setOnAction(e -> password.requestFocus());
        signIn.setMaxWidth(Double.MAX_VALUE);
        signIn.setDefaultButton(true);
        signIn.setOnAction(e -> signIn());

        VBox fields = new VBox(6, Ui.label("Username", "form-label"), username);
        VBox secret = new VBox(6, Ui.label("Password", "form-label"), password);
        serverStatus.setAlignment(Pos.TOP_LEFT);

        VBox demo = new VBox(0,
                demoAccount("tunis.dispatch", "Sarra Ben Salah", "Dispatcher · TUN"),
                demoAccount("tunis.supervisor", "Youssef Trabelsi", "Supervisor · TUN"),
                demoAccount("ariana.dispatch", "Ines Gharbi", "Dispatcher · ARI"),
                demoAccount("benarous.dispatch", "Karim Jaziri", "Dispatcher · BEN"));

        Region rule = Ui.rule();
        VBox panel = new VBox(title, subtitle, serverStatus, fields, secret, signIn, error, rule,
                Ui.overline("Demonstration accounts"), demo,
                Ui.wrapped("Select an account to fill in the form. Password: " + DEMO_PASSWORD, "form-hint"),
                Ui.spacer(), Ui.label("RESQNET " + com.resqnet.common.config.Version.current() + " · " + backend.endpoint(),
                        "text-muted", "text-xsmall"));
        VBox.setMargin(subtitle, new Insets(6, 0, 18, 0));
        VBox.setMargin(serverStatus, new Insets(0, 0, 18, 0));
        VBox.setMargin(secret, new Insets(14, 0, 20, 0));
        VBox.setMargin(error, new Insets(10, 0, 0, 0));
        VBox.setMargin(rule, new Insets(16, 0, 16, 0));
        VBox.setMargin(demo, new Insets(8, 0, 8, 0));
        panel.getStyleClass().add("login-panel");
        panel.setPrefWidth(440);
        panel.setMinWidth(400);
        panel.setMaxWidth(460);
        return panel;
    }

    private HBox demoAccount(String user, String name, String role) {
        VBox who = Ui.col(1, Ui.label(name, "text-strong", "text-small"), Ui.code(user, "text-xsmall"));
        HBox row = new HBox(10, Ui.grow(who), Ui.label(role, "text-muted", "text-small"));
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("demo-row");
        row.setOnMouseClicked(e -> {
            username.setText(user);
            password.setText(DEMO_PASSWORD);
            signIn.requestFocus();
        });
        return row;
    }

    private void checkServer() {
        serverStatus.getChildren().setAll(Ui.dot(Ui.Tone.NEUTRAL),
                Ui.label("Contacting the coordination server...", "text-muted", "text-small"));
        Async.run(backend::ping, info -> serverStatus.getChildren().setAll(Ui.dot(Ui.Tone.OK),
                Ui.label("Coordination server available (version " + info.version() + ")", "text-secondary", "text-small")),
                message -> {
                    Label retry = Ui.link("Retry", this::checkServer);
                    Label text = Ui.wrapped("Coordination server unreachable at " + backend.endpoint()
                            + ". Start the backend, then retry.", "form-error");
                    text.setMaxWidth(300);
                    serverStatus.getChildren().setAll(Ui.dot(Ui.Tone.CRITICAL), Ui.grow(text), retry);
                });
    }

    private void signIn() {
        error.setText("");
        String user = username.getText() == null ? "" : username.getText().strip();
        char[] secret = password.getPassword() == null ? new char[0] : password.getPassword().toCharArray();
        if (user.isEmpty() || secret.length == 0) {
            error.setText("Enter your username and password.");
            return;
        }
        signIn.setDisable(true);
        signIn.setText("Signing in...");
        Async.run(() -> backend.login(user, secret), onLogin::accept, message -> {
            signIn.setDisable(false);
            signIn.setText("Sign in");
            error.setText(message);
            checkServer();
        });
    }

    /** Used by the screenshot tour and demonstrations: signs in without typing. */
    public void autoLogin(String user) {
        username.setText(user);
        password.setText(DEMO_PASSWORD);
        signIn();
    }
}
