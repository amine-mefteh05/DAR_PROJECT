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
import java.util.function.Function;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.javafx.FontIcon;

/**
 * Components of the RESQNET design system (see docs/DESIGN_SYSTEM.md). Pages are assembled from these
 * factories only, so that type, spacing and the colour vocabulary stay consistent; every visual value
 * lives in resqnet.css.
 */
public final class Ui {

    /** The only colour meanings of the interface. */
    public enum Tone {
        CRITICAL("critical"), ATTENTION("attention"), OK("ok"), ACTIVE("active"), RETURNING("returning"),
        NEUTRAL("neutral"), INACTIVE("hollow");

        private final String css;

        Tone(String css) {
            this.css = css;
        }

        public String css() {
            return css;
        }
    }

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
            .withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter TIME_SECONDS = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ENGLISH)
            .withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH)
            .withZone(ZoneId.systemDefault());

    private Ui() {
    }

    // ------------------------------------------------------------------ primitives

    public static FontIcon icon(Ikon ikon, int size, String... styles) {
        FontIcon icon = new FontIcon(ikon);
        icon.setIconSize(size);
        icon.getStyleClass().addAll(styles);
        return icon;
    }

    public static Label label(String text, String... styles) {
        Label label = new Label(text);
        label.getStyleClass().addAll(styles);
        return label;
    }

    /** Multi-line text that never gets truncated vertically. */
    public static Label wrapped(String text, String... styles) {
        Label label = label(text, styles);
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        return label;
    }

    /** Identifiers (incident and team codes), set in the monospaced face. */
    public static Label code(String text, String... styles) {
        Label label = label(text, "code-text");
        label.getStyleClass().addAll(styles);
        label.setMinWidth(Region.USE_PREF_SIZE);
        return label;
    }

    /** Small uppercase label for groups, table headers and legends. */
    public static Label overline(String text) {
        Label label = label(text.toUpperCase(Locale.ENGLISH), "overline");
        label.setMinWidth(Region.USE_PREF_SIZE);
        return label;
    }

    /** Text action (navigation inside the application). */
    public static Label link(String text, Runnable action) {
        Label link = label(text, "link");
        link.setMinWidth(Region.USE_PREF_SIZE);
        link.setOnMouseClicked(e -> action.run());
        return link;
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

    public static Region rule() {
        Region rule = new Region();
        rule.getStyleClass().add("rule");
        return rule;
    }

    public static Region vrule() {
        Region rule = new Region();
        rule.getStyleClass().add("vrule");
        return rule;
    }

    public static <T extends Node> T grow(T node) {
        HBox.setHgrow(node, Priority.ALWAYS);
        VBox.setVgrow(node, Priority.ALWAYS);
        if (node instanceof Region r) {
            r.setMaxWidth(Double.MAX_VALUE);
        }
        return node;
    }

    /** Fixed-width column of a list row. */
    public static <T extends Region> T width(T region, double width) {
        region.setMinWidth(width);
        region.setPrefWidth(width);
        region.setMaxWidth(width);
        return region;
    }

    /** Never shrinks below its natural width (actions and status labels are never truncated). */
    public static <T extends Region> T fixed(T region) {
        region.setMinWidth(Region.USE_PREF_SIZE);
        return region;
    }

    public static <T extends Node> T tip(T node, String text) {
        Tooltip tooltip = new Tooltip(text);
        tooltip.setShowDelay(javafx.util.Duration.millis(350));
        tooltip.setWrapText(true);
        tooltip.setMaxWidth(340);
        Tooltip.install(node, tooltip);
        return node;
    }

    // ------------------------------------------------------------------ containers

    /** Panel: white surface with a hairline border and an optional header (title, subtitle, actions). */
    public static VBox panel(String title, String subtitle, Node headerRight, Node body) {
        VBox panel = new VBox();
        panel.getStyleClass().add("panel");
        if (title != null) {
            panel.getChildren().add(panelHeader(title, subtitle, headerRight));
        }
        if (body != null) {
            panel.getChildren().add(body);
            VBox.setVgrow(body, Priority.ALWAYS);
        }
        return panel;
    }

    public static HBox panelHeader(String title, String subtitle, Node right) {
        VBox titles = col(2, label(title, "section-title"));
        if (subtitle != null) {
            titles.getChildren().add(label(subtitle, "section-subtitle"));
        }
        titles.setMinWidth(0);
        HBox header = row(12, grow(titles));
        if (right != null) {
            header.getChildren().add(right);
        }
        header.getStyleClass().add("panel-header");
        return header;
    }

    /** Padded content area of a panel. */
    public static VBox body(double spacing, Node... children) {
        VBox body = new VBox(spacing, children);
        body.getStyleClass().add("panel-body");
        return body;
    }

    /** Inline message: critical problem, attention point, confirmation or neutral information. */
    public static HBox notice(Tone tone, Ikon ikon, String title, String text) {
        VBox texts = new VBox(2);
        if (title != null) {
            texts.getChildren().add(wrapped(title, "notice-title"));
        }
        if (text != null) {
            texts.getChildren().add(wrapped(text, "notice-text"));
        }
        HBox box = new HBox(10, icon(ikon, 17), grow(texts));
        box.setAlignment(Pos.TOP_LEFT);
        box.getStyleClass().addAll("notice", tone.css());
        return box;
    }

    public static VBox empty(Ikon ikon, String title, String text) {
        VBox box = new VBox();
        box.getStyleClass().add("empty");
        if (ikon != null) {
            box.getChildren().add(icon(ikon, 24));
        }
        box.getChildren().add(label(title, "empty-title"));
        if (text != null) {
            Label body = wrapped(text, "empty-text");
            body.setMaxWidth(340);
            box.getChildren().add(body);
        }
        box.setAlignment(Pos.CENTER);
        return box;
    }

    /** Two-column definition list: label, then value. */
    public static GridPane facts(double labelWidth) {
        GridPane grid = new GridPane();
        grid.setHgap(14);
        grid.setVgap(8);
        ColumnConstraints key = new ColumnConstraints();
        key.setMinWidth(labelWidth);
        key.setPrefWidth(labelWidth);
        ColumnConstraints value = new ColumnConstraints();
        value.setHgrow(Priority.ALWAYS);
        value.setFillWidth(true);
        grid.getColumnConstraints().addAll(key, value);
        return grid;
    }

    public static void fact(GridPane grid, String label, Node value) {
        int row = grid.getRowCount();
        Label key = label(label, "fact-label");
        GridPane.setValignment(key, VPos.TOP);
        grid.add(key, 0, row);
        grid.add(value, 1, row);
    }

    public static void fact(GridPane grid, String label, String value) {
        fact(grid, label, wrapped(value == null || value.isBlank() ? "–" : value, "fact-value"));
    }

    // ------------------------------------------------------------------ figures

    /** One cell of a figure strip: label, value (with unit) and a short note carrying an optional meaning. */
    public static VBox figure(String label, String value, String unit, String note, Tone noteTone) {
        HBox values = new HBox(5, label(value, "figure"));
        values.setAlignment(Pos.BASELINE_LEFT);
        if (unit != null) {
            values.getChildren().add(label(unit, "figure-unit"));
        }
        Label noteLabel = label(note == null ? "" : note, "figure-note");
        if (noteTone == Tone.CRITICAL) {
            noteLabel.getStyleClass().addAll("text-critical", "text-strong");
        } else if (noteTone == Tone.ATTENTION) {
            noteLabel.getStyleClass().addAll("text-attention", "text-strong");
        } else if (noteTone == Tone.OK) {
            noteLabel.getStyleClass().add("text-ok");
        }
        VBox cell = new VBox(3, label(label, "figure-label"), values, noteLabel);
        cell.getStyleClass().add("strip-cell");
        HBox.setHgrow(cell, Priority.ALWAYS);
        cell.setMaxWidth(Double.MAX_VALUE);
        cell.setMinWidth(0);
        return cell;
    }

    /** Horizontal strip of figures separated by hairline rules. */
    public static void fillStrip(HBox strip, VBox... cells) {
        strip.getChildren().setAll(cells);
        if (cells.length > 0) {
            cells[cells.length - 1].getStyleClass().add("last");
        }
    }

    // ------------------------------------------------------------------ status vocabulary

    public static Region dot(Tone tone) {
        Region dot = new Region();
        dot.getStyleClass().addAll("dot", tone.css());
        return dot;
    }

    /** Status indicator: coloured dot and plain-language label. */
    public static HBox status(Tone tone, String text) {
        HBox box = row(7, dot(tone), label(text));
        box.getStyleClass().addAll("status", tone.css());
        return fixed(box);
    }

    public static String incidentStatusText(IncidentStatus status) {
        return switch (status) {
            case REPORTED -> "Awaiting dispatch";
            case DISPATCHED -> "Dispatched";
            case ON_SCENE -> "On scene";
            case RESOLVED -> "Resolved";
            case CLOSED -> "Closed";
            case CANCELLED -> "Cancelled";
        };
    }

    public static Tone incidentStatusTone(IncidentStatus status) {
        return switch (status) {
            case REPORTED -> Tone.ATTENTION;
            case DISPATCHED, ON_SCENE -> Tone.ACTIVE;
            case RESOLVED -> Tone.OK;
            case CLOSED, CANCELLED -> Tone.NEUTRAL;
        };
    }

    public static HBox incidentStatus(IncidentStatus status) {
        return status(incidentStatusTone(status), incidentStatusText(status));
    }

    public static String teamStatusText(TeamStatus status) {
        return switch (status) {
            case AVAILABLE -> "Available";
            case EN_ROUTE -> "En route";
            case ON_SCENE -> "On scene";
            case RETURNING -> "Returning to base";
            case OUT_OF_SERVICE -> "Out of service";
        };
    }

    public static Tone teamStatusTone(TeamStatus status) {
        return switch (status) {
            case AVAILABLE -> Tone.OK;
            case EN_ROUTE, ON_SCENE -> Tone.ACTIVE;
            case RETURNING -> Tone.RETURNING;
            case OUT_OF_SERVICE -> Tone.INACTIVE;
        };
    }

    public static HBox teamStatus(TeamStatus status) {
        return status(teamStatusTone(status), teamStatusText(status));
    }

    public static String linkText(LinkStatus link) {
        return switch (link) {
            case ONLINE -> "Online";
            case LOST -> "Signal lost";
            case UNKNOWN -> "No signal yet";
        };
    }

    public static Tone linkTone(LinkStatus link) {
        return switch (link) {
            case ONLINE -> Tone.OK;
            case LOST -> Tone.CRITICAL;
            case UNKNOWN -> Tone.NEUTRAL;
        };
    }

    /** Radio link of a unit with the age of its last heartbeat, e.g. "Online · 2 s ago". */
    public static HBox linkStatus(LinkStatus link, Instant lastHeartbeat) {
        return status(linkTone(link), linkText(link) + (lastHeartbeat == null ? "" : " · " + ago(lastHeartbeat)));
    }

    public static String healthText(HealthState state) {
        return switch (state) {
            case UP -> "Operational";
            case DEGRADED -> "Degraded";
            case DOWN -> "Down";
            case UNKNOWN -> "Unknown";
        };
    }

    public static Tone healthTone(HealthState state) {
        return switch (state) {
            case UP -> Tone.OK;
            case DEGRADED -> Tone.ATTENTION;
            case DOWN -> Tone.CRITICAL;
            case UNKNOWN -> Tone.NEUTRAL;
        };
    }

    public static HBox healthStatus(HealthState state) {
        return status(healthTone(state), healthText(state));
    }

    public static Tone tone(EventLevel level) {
        return switch (level) {
            case CRITICAL -> Tone.CRITICAL;
            case WARNING -> Tone.ATTENTION;
            case INFO -> Tone.NEUTRAL;
        };
    }

    public static String severityClass(Severity severity) {
        return "sev-" + severity.level();
    }

    public static Region severitySquare(Severity severity) {
        Region square = new Region();
        square.getStyleClass().addAll("sev-square", severityClass(severity));
        return square;
    }

    /** Full-height severity bar on the left edge of a list row. */
    public static Region severityBar(Severity severity) {
        Region bar = new Region();
        bar.getStyleClass().addAll("sev-bar", severityClass(severity));
        bar.setMaxHeight(Double.MAX_VALUE);
        return bar;
    }

    public static HBox severity(Severity severity) {
        HBox box = row(7, severitySquare(severity), label(severity.label()));
        box.getStyleClass().addAll("severity", severityClass(severity));
        return fixed(box);
    }

    /** Bordered metadata tag; variants: code, attention, critical, ok, strong. */
    public static Label tag(String text, String... variants) {
        Label tag = label(text, "tag");
        tag.getStyleClass().addAll(variants);
        tag.setMinWidth(Region.USE_PREF_SIZE);
        return tag;
    }

    /** Neutral meter (0..1) used for match scores: a score is a quantity, not a state, so it carries no colour. */
    public static StackPane meter(double ratio, double width) {
        Region track = new Region();
        track.getStyleClass().add("meter");
        Region fill = new Region();
        fill.getStyleClass().add("meter-fill");
        double value = width * Math.max(0, Math.min(1, ratio));
        fill.setMinWidth(value);
        fill.setPrefWidth(value);
        fill.setMaxWidth(value);
        StackPane meter = new StackPane(track, fill);
        meter.setAlignment(Pos.CENTER_LEFT);
        return width(meter, width);
    }

    // ------------------------------------------------------------------ buttons

    private static Button button(String text, Ikon ikon, String variant) {
        Button button = new Button(text);
        if (ikon != null) {
            button.setGraphic(icon(ikon, 16));
        }
        button.getStyleClass().addAll("btn", variant);
        button.setMinWidth(Region.USE_PREF_SIZE);
        return button;
    }

    /** Main action of a view (graphite). */
    public static Button primary(String text, Ikon ikon) {
        return button(text, ikon, "primary");
    }

    public static Button secondary(String text, Ikon ikon) {
        return button(text, ikon, "secondary");
    }

    public static Button ghost(String text, Ikon ikon) {
        return button(text, ikon, "ghost");
    }

    /** Destructive action proposed in a view (outlined red). */
    public static Button danger(String text, Ikon ikon) {
        return button(text, ikon, "danger");
    }

    /** Confirmation of a destructive action inside a dialog (filled red). */
    public static Button dangerPrimary(String text, Ikon ikon) {
        return button(text, ikon, "danger-primary");
    }

    public static <T extends ButtonBase> T small(T button) {
        button.getStyleClass().add("small");
        if (button.getGraphic() instanceof FontIcon icon) {
            icon.setIconSize(14);
        }
        return button;
    }

    public static Button iconButton(Ikon ikon, String tooltip) {
        Button button = new Button(null, icon(ikon, 17));
        button.getStyleClass().add("icon-btn");
        if (tooltip != null) {
            tip(button, tooltip);
        }
        return button;
    }

    // ------------------------------------------------------------------ segmented control

    /** One option of a segmented control, with a live count. */
    public static final class Segment extends ToggleButton {

        private final Label count = label("", "segment-count");

        public Segment(String text, ToggleGroup group, Object value) {
            super(text);
            setGraphic(count);
            setContentDisplay(ContentDisplay.RIGHT);
            getStyleClass().add("segment");
            setToggleGroup(group);
            setUserData(value);
            setMinWidth(Region.USE_PREF_SIZE);
        }

        public void setCount(long value) {
            count.setText(String.valueOf(value));
        }
    }

    public static HBox segmented(ToggleButton... segments) {
        HBox box = new HBox(segments);
        box.getStyleClass().add("segmented");
        box.setAlignment(Pos.CENTER_LEFT);
        if (segments.length > 0) {
            segments[segments.length - 1].getStyleClass().add("last");
        }
        box.setMaxWidth(Region.USE_PREF_SIZE);
        return fixed(box);
    }

    /** Keeps one option of a toggle group selected at all times. */
    public static void keepSelection(ToggleGroup group) {
        group.selectedToggleProperty().addListener((o, previous, now) -> {
            if (now == null && previous != null) {
                previous.setSelected(true);
            }
        });
    }

    // ------------------------------------------------------------------ tables

    /** Column rendering each row object with a node factory (tables of the design system are not sortable). */
    public static <T> TableColumn<T, T> column(String title, double width, Function<T, Node> render) {
        TableColumn<T, T> column = new TableColumn<>(title.toUpperCase(Locale.ENGLISH));
        column.setPrefWidth(width);
        column.setMinWidth(Math.min(width, 56));
        column.setSortable(false);
        column.setReorderable(false);
        column.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue()));
        column.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                setText(null);
                setGraphic(empty || item == null ? null : render.apply(item));
            }
        });
        return column;
    }

    // ------------------------------------------------------------------ interaction helpers

    /** Where an incident is: its address, or its coordinates when no address was given. */
    public static String place(com.resqnet.common.dto.IncidentDto incident) {
        return incident.address() == null || incident.address().isBlank()
                ? String.format(Locale.ROOT, "%.4f, %.4f", incident.location().latitude(), incident.location().longitude())
                : incident.address();
    }

    /** A click on a button placed inside a clickable row must not also trigger the row. */
    public static void stopClicks(Node button) {
        button.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_CLICKED, javafx.scene.input.MouseEvent::consume);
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

    /** Elapsed time since an instant, e.g. "12 min" or "1 h 05". */
    public static String elapsed(Instant since) {
        if (since == null) {
            return "–";
        }
        long minutes = Math.max(0, Duration.between(since, Instant.now()).toMinutes());
        return minutes < 60 ? minutes + " min" : String.format(Locale.ENGLISH, "%d h %02d", minutes / 60, minutes % 60);
    }

    public static String time(Instant instant) {
        return instant == null ? "–" : TIME.format(instant);
    }

    public static String timeSeconds(Instant instant) {
        return instant == null ? "–" : TIME_SECONDS.format(instant);
    }

    public static String dateTime(Instant instant) {
        return instant == null ? "–" : DATE_TIME.format(instant);
    }

    public static String number(double value, int decimals) {
        return String.format(Locale.ENGLISH, "%." + decimals + "f", value);
    }

    /** Display-only converter for combo boxes. */
    public static <T> javafx.util.StringConverter<T> converter(Function<T, String> toText) {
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
}
