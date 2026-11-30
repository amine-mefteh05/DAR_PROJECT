package com.resqnet.console.ui;

import atlantafx.base.controls.CustomTextField;
import atlantafx.base.controls.PasswordTextField;
import com.resqnet.common.dto.OperatorSession;
import com.resqnet.console.service.Async;
import com.resqnet.console.service.Backend;
import java.util.function.Consumer;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignA;
import org.kordamp.ikonli.materialdesign2.MaterialDesignB;
import org.kordamp.ikonli.materialdesign2.MaterialDesignL;
import org.kordamp.ikonli.materialdesign2.MaterialDesignR;
import org.kordamp.ikonli.materialdesign2.MaterialDesignT;

/** Sign-in screen: connectivity check (RMI through JNDI), credentials and demo accounts. */
public final class LoginView extends HBox {

    private static final String DEMO_PASSWORD = "resqnet2026";

    private final Backend backend;
    private final Consumer<OperatorSession> onLogin;
    private final CustomTextField username = new CustomTextField();
    private final PasswordTextField password = new PasswordTextField();
    private final Label error = Ui.label("", "form-error");
    private final HBox serverStatus = new HBox(8);
    private final Button signIn = Ui.primary("Sign in", null);

    public LoginView(Backend backend, Consumer<OperatorSession> onLogin) {
        this.backend = backend;
        this.onLogin = onLogin;
        getStyleClass().add("login-root");
        VBox hero = hero();
        HBox.setHgrow(hero, Priority.ALWAYS);
        getChildren().addAll(hero, form());
        checkServer();
    }

    private VBox hero() {
        Label brand = Ui.label("RESQNET", "brand-name");
        brand.setStyle("-fx-font-size: 22px;");
        HBox brandRow = Ui.row(12, Logo.create(42), brand);

        Label title = Ui.label("Every rescue,\ncoordinated in real time.", "hero-title");
        Label subtitle = Ui.label("Distributed emergency coordination platform connecting the civil protection centers "
                + "of Greater Tunis with their rescue teams in the field.", "hero-subtitle");
        subtitle.setMaxWidth(560);

        VBox features = new VBox(18,
                feature(MaterialDesignT.TRANSIT_CONNECTION_VARIANT, "Live coordination between centers",
                        "Incidents, dispatches and alerts broadcast instantly over JMS"),
                feature(MaterialDesignB.BRAIN, "Explainable dispatch recommendations",
                        "A Python decision engine ranks the teams, reached through CORBA"),
                feature(MaterialDesignR.RADIO_TOWER, "Field telemetry and failure detection",
                        "Units report positions over UDP, silent units are flagged within seconds"));

        FlowPane tech = new FlowPane(8, 8);
        for (String t : new String[] {"Java RMI", "JMS · ActiveMQ Artemis", "CORBA · JacORB / omniORBpy", "UDP", "JNDI",
                "PostgreSQL", "JavaFX"}) {
            tech.getChildren().add(Ui.badge(t, "outline"));
        }
        VBox hero = new VBox(28, brandRow, Ui.spacer(), title, subtitle, features, Ui.spacer(), tech);
        hero.getStyleClass().add("login-hero");
        return hero;
    }

    private static HBox feature(Ikon ikon, String title, String text) {
        HBox row = Ui.row(14, Ui.toneIcon(ikon, "info", 20, "kpi-icon"),
                Ui.col(2, Ui.label(title, "hero-feature-title"), Ui.label(text, "hero-feature-text")));
        row.getStyleClass().add("hero-feature");
        return row;
    }

    private VBox form() {
        Label title = Ui.label("Sign in", "page-title");
        title.setStyle("-fx-font-size: 26px;");
        Label subtitle = Ui.label("Access the operator console of your coordination center.", "text-secondary");

        username.setPromptText("Username");
        username.setLeft(Ui.icon(MaterialDesignA.ACCOUNT_OUTLINE, 17));
        password.setPromptText("Password");
        password.setLeft(Ui.icon(MaterialDesignL.LOCK_OUTLINE, 17));
        password.setOnAction(e -> signIn());
        signIn.setMaxWidth(Double.MAX_VALUE);
        signIn.setDefaultButton(true);
        signIn.setStyle("-fx-padding: 11 14 11 14; -fx-font-size: 14px;");
        signIn.setOnAction(e -> signIn());
        error.setWrapText(true);

        FlowPane demo = new FlowPane(8, 8);
        demo.getChildren().addAll(
                demoAccount("tunis.dispatch", "Sarra Ben Salah", "Dispatcher · TUN"),
                demoAccount("tunis.supervisor", "Youssef Trabelsi", "Supervisor · TUN"),
                demoAccount("ariana.dispatch", "Ines Gharbi", "Dispatcher · ARI"),
                demoAccount("benarous.dispatch", "Karim Jaziri", "Dispatcher · BEN"));

        VBox fields = new VBox(10, Ui.label("Username", "form-label"), username, Ui.label("Password", "form-label"), password);
        VBox form = new VBox(16, title, subtitle, serverStatus, fields, signIn, error, Ui.hline(),
                Ui.label("DEMO ACCOUNTS (password " + DEMO_PASSWORD + ")", "section-label"), demo);
        form.getStyleClass().add("login-form");
        form.setAlignment(Pos.CENTER_LEFT);
        form.setPrefWidth(500);
        form.setMinWidth(460);
        form.setPadding(new Insets(48, 56, 48, 56));
        return form;
    }

    private VBox demoAccount(String user, String name, String role) {
        VBox chip = new VBox(2, Ui.label(name, "text-primary", "text-small", "text-strong"), Ui.label(role, "text-muted", "text-small"));
        chip.getStyleClass().add("demo-chip");
        chip.setPrefWidth(185);
        chip.setOnMouseClicked(e -> {
            username.setText(user);
            password.setText(DEMO_PASSWORD);
            signIn.requestFocus();
        });
        return chip;
    }

    private void checkServer() {
        serverStatus.getChildren().setAll(Ui.dot("unknown"), Ui.label("Contacting the coordination server...", "text-muted", "text-small"));
        Async.run(backend::ping, info -> serverStatus.getChildren().setAll(Ui.dot("online"),
                Ui.label("Connected to " + info.product() + " " + info.version() + "  ·  " + backend.endpoint(),
                        "text-secondary", "text-small")), message -> {
            Hyperlink retry = new Hyperlink("Retry");
            retry.setOnAction(e -> checkServer());
            serverStatus.getChildren().setAll(Ui.dot("lost"),
                    Ui.label("Server unreachable at " + backend.endpoint() + " (start the backend)", "form-error"), retry);
        });
        serverStatus.setAlignment(Pos.CENTER_LEFT);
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
        Async.run(() -> backend.login(user, secret), session -> onLogin.accept(session), message -> {
            signIn.setDisable(false);
            signIn.setText("Sign in");
            error.setText(message);
            checkServer();
        });
    }

    /** Used by the screenshot tour and demos: signs in without typing. */
    public void autoLogin(String user) {
        username.setText(user);
        password.setText(DEMO_PASSWORD);
        signIn();
    }
}
