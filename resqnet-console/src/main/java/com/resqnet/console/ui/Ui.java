package com.resqnet.console.ui;

import com.resqnet.common.model.EventLevel;
import com.resqnet.common.model.HealthState;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.Severity;
import com.resqnet.common.model.TeamStatus;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.javafx.FontIcon;

/** Small factory of the RESQNET visual components, so that every page shares one visual language. */
public final class Ui {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
            .withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter TIME_SECONDS = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ENGLISH)
            .withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH)
            .withZone(ZoneId.systemDefault());

    private Ui() {
    }

    // ------------------------------------------------------------------ primitives

    public static FontIcon icon(Ikon ikon, int size) {
        FontIcon icon = new FontIcon(ikon);
        icon.setIconSize(size);
        return icon;
    }

    public static FontIcon icon(Ikon ikon, int size, String color) {
        FontIcon icon = icon(ikon, size);
        icon.setIconColor(Color.web(color));
        return icon;
    }

    public static Label label(String text, String... styles) {
        Label label = new Label(text);
        label.getStyleClass().addAll(styles);
        return label;
    }

    public static HBox row(double spacing, Node... children) {
        HBox box = new HBox(spacing, children);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    public static VBox col(double spacing, Node... children) {
        return new VBox(spacing, children);
    }

    public static Region spacer() {
        Region region = new Region();
        HBox.setHgrow(region, Priority.ALWAYS);
        VBox.setVgrow(region, Priority.ALWAYS);
        return region;
    }

    public static Region hline() {
        Region line = new Region();
        line.getStyleClass().add("separator-line");
        return line;
    }

    public static <T extends Node> T grow(T node) {
        HBox.setHgrow(node, Priority.ALWAYS);
        VBox.setVgrow(node, Priority.ALWAYS);
        if (node instanceof Region r) {
            r.setMaxWidth(Double.MAX_VALUE);
        }
        return node;
    }

    public static <T extends Node> T tip(T node, String text) {
        Tooltip.install(node, new Tooltip(text));
        return node;
    }

    // ------------------------------------------------------------------ containers

    /** Card with a header (title, optional subtitle and right-side actions) and a content node. */
    public static VBox card(String title, String subtitle, Node headerRight, Node content) {
        VBox titles = col(2, label(title, "card-title"));
        if (subtitle != null) {
            titles.getChildren().add(label(subtitle, "card-subtitle"));
        }
        HBox header = row(10, titles, spacer());
        if (headerRight != null) {
            header.getChildren().add(headerRight);
        }
        VBox card = new VBox(header);
        card.getStyleClass().add("card");
        if (content != null) {
            card.getChildren().add(content);
            VBox.setVgrow(content, Priority.ALWAYS);
        }
        return card;
    }

    public static StackPane toneIcon(Ikon ikon, String tone, int iconSize, String containerClass) {
        StackPane box = new StackPane(icon(ikon, iconSize));
        box.getStyleClass().addAll(containerClass, "tone-" + tone);
        return box;
    }

    public static VBox emptyState(Ikon ikon, String title, String text) {
        Label body = label(text, "empty-text");
        body.setMaxWidth(320);
        VBox box = new VBox(icon(ikon, 40), label(title, "empty-title"), body);
        box.getStyleClass().add("empty-state");
        return box;
    }

    // ------------------------------------------------------------------ buttons

    public static Button button(String text, Ikon ikon, String style) {
        Button button = new Button(text);
        if (ikon != null) {
            button.setGraphic(icon(ikon, 16));
        }
        button.getStyleClass().add(style);
        button.setMinWidth(Region.USE_PREF_SIZE); // actions never get truncated, text around them does
        return button;
    }

    /** Toggle chip used by filters; never shrinks below its natural width. */
    public static javafx.scene.control.ToggleButton chip(String text, javafx.scene.control.ToggleGroup group) {
        javafx.scene.control.ToggleButton chip = new javafx.scene.control.ToggleButton(text);
        chip.getStyleClass().add("filter-chip");
        chip.setUserData(text);
        chip.setToggleGroup(group);
        chip.setMinWidth(Region.USE_PREF_SIZE);
        return chip;
    }

    public static <T extends Region> T fixed(T region) {
        region.setMinWidth(Region.USE_PREF_SIZE);
        return region;
    }

    public static Button primary(String text, Ikon ikon) {
        return button(text, ikon, "btn-primary");
    }

    public static Button ghost(String text, Ikon ikon) {
        return button(text, ikon, "btn-ghost");
    }

    // ------------------------------------------------------------------ badges

    public static Label badge(String text, String variant) {
        Label label = new Label(text);
        label.getStyleClass().addAll("badge", "badge-" + variant);
        label.setMinWidth(Region.USE_PREF_SIZE);
        return label;
    }

    public static String severityTone(Severity severity) {
        return switch (severity) {
            case CRITICAL -> "critical";
            case HIGH -> "high";
            case MODERATE -> "moderate";
            case LOW -> "low";
        };
    }

    public static String severityColor(Severity severity) {
        return switch (severity) {
            case CRITICAL -> "#ff4d4f";
            case HIGH -> "#ff8a3d";
            case MODERATE -> "#f5c04a";
            case LOW -> "#3dd68c";
        };
    }

    public static Label severityBadge(Severity severity) {
        return badge(severity.label().toUpperCase(Locale.ENGLISH), severityTone(severity));
    }

    public static Label incidentStatusBadge(IncidentStatus status) {
        String variant = switch (status) {
            case REPORTED -> "critical";
            case DISPATCHED -> "info";
            case ON_SCENE -> "violet";
            case RESOLVED -> "low";
            case CLOSED, CANCELLED -> "neutral";
        };
        return badge(status.label(), variant);
    }

    public static String teamStatusVariant(TeamStatus status) {
        return switch (status) {
            case AVAILABLE -> "low";
            case EN_ROUTE -> "info";
            case ON_SCENE -> "violet";
            case RETURNING -> "teal";
            case OUT_OF_SERVICE -> "neutral";
        };
    }

    public static String teamStatusColor(TeamStatus status) {
        return switch (status) {
            case AVAILABLE -> "#3dd68c";
            case EN_ROUTE -> "#4c8dff";
            case ON_SCENE -> "#b57bff";
            case RETURNING -> "#2bc7c9";
            case OUT_OF_SERVICE -> "#6b7a93";
        };
    }

    public static Label teamStatusBadge(TeamStatus status) {
        return badge(status.label(), teamStatusVariant(status));
    }

    public static Region dot(String variant) {
        Region dot = new Region();
        dot.getStyleClass().addAll("dot", "dot-" + variant);
        return dot;
    }

    public static String linkVariant(LinkStatus link) {
        return switch (link) {
            case ONLINE -> "online";
            case LOST -> "lost";
            case UNKNOWN -> "unknown";
        };
    }

    public static String healthVariant(HealthState state) {
        return switch (state) {
            case UP -> "online";
            case DEGRADED -> "degraded";
            case DOWN -> "lost";
            case UNKNOWN -> "unknown";
        };
    }

    public static String levelTone(EventLevel level) {
        return switch (level) {
            case CRITICAL -> "critical";
            case WARNING -> "warning";
            case INFO -> "info";
        };
    }

    /** Link status with the age of the last heartbeat, e.g. "Online · 1 s ago". */
    public static HBox linkIndicator(LinkStatus link, Instant lastHeartbeat) {
        String text = link.label() + (lastHeartbeat == null ? "" : " · " + ago(lastHeartbeat));
        return row(6, dot(linkVariant(link)), label(text, "text-muted", "text-small"));
    }

    // ------------------------------------------------------------------ bars

    /** Horizontal progress bar (ratio in [0, 1]). */
    public static StackPane bar(double ratio, String fill) {
        Region track = new Region();
        track.getStyleClass().add("bar-track");
        Region value = new Region();
        value.getStyleClass().addAll("bar-fill", "fill-" + fill);
        StackPane bar = new StackPane(track, value);
        bar.setAlignment(Pos.CENTER_LEFT);
        double clamped = Math.max(0, Math.min(1, ratio));
        value.maxWidthProperty().bind(bar.widthProperty().multiply(clamped));
        value.minWidthProperty().bind(bar.widthProperty().multiply(clamped));
        bar.setMinHeight(6);
        bar.setPadding(Insets.EMPTY);
        return bar;
    }

    // ------------------------------------------------------------------ formatting

    public static String ago(Instant instant) {
        if (instant == null) {
            return "never";
        }
        long seconds = Math.max(0, Duration.between(instant, Instant.now()).toSeconds());
        if (seconds < 5) {
            return "just now";
        }
        if (seconds < 60) {
            return seconds + " s ago";
        }
        if (seconds < 3600) {
            return seconds / 60 + " min ago";
        }
        if (seconds < 86_400) {
            return seconds / 3600 + " h ago";
        }
        return seconds / 86_400 + " d ago";
    }

    public static String elapsed(Instant since) {
        if (since == null) {
            return "-";
        }
        long minutes = Math.max(0, Duration.between(since, Instant.now()).toMinutes());
        return minutes < 60 ? minutes + " min" : minutes / 60 + " h " + minutes % 60 + " min";
    }

    public static String time(Instant instant) {
        return instant == null ? "-" : TIME.format(instant);
    }

    public static String timeSeconds(Instant instant) {
        return instant == null ? "-" : TIME_SECONDS.format(instant);
    }

    public static String dateTime(Instant instant) {
        return instant == null ? "-" : DATE_TIME.format(instant);
    }

    public static String number(double value, int decimals) {
        return String.format(Locale.ENGLISH, "%." + decimals + "f", value);
    }

    /** Display-only converter for combo boxes. */
    public static <T> javafx.util.StringConverter<T> converter(java.util.function.Function<T, String> toText) {
        return new javafx.util.StringConverter<>() {
            @Override
            public String toString(T value) {
                return value == null ? "" : toText.apply(value);
            }

            @Override
            public T fromString(String text) {
                return null;
            }
        };
    }

    public static String initials(String name) {
        String[] parts = name.trim().split("\\s+");
        String first = parts[0].substring(0, 1);
        String last = parts.length > 1 ? parts[parts.length - 1].substring(0, 1) : "";
        return (first + last).toUpperCase(Locale.ENGLISH);
    }
}
