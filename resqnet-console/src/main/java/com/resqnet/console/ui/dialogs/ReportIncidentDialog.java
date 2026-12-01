package com.resqnet.console.ui.dialogs;

import atlantafx.base.theme.Styles;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.NewIncidentRequest;
import com.resqnet.common.model.EventLevel;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.Severity;
import com.resqnet.console.service.Async;
import com.resqnet.console.ui.AppContext;
import com.resqnet.console.ui.Icons;
import com.resqnet.console.ui.Ui;
import java.util.List;
import java.util.Locale;
import javafx.collections.FXCollections;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.materialdesign2.MaterialDesignP;

/** Incident report form. Every field is validated here, then again by the coordination server. */
public final class ReportIncidentDialog {

    /** Quick locations of Greater Tunis, to fill the form fast during an emergency call. */
    private record Place(String name, double lat, double lon) {
        @Override
        public String toString() {
            return name;
        }
    }

    private static final List<Place> PLACES = List.of(
            new Place("Le Bardo, Avenue Habib Bourguiba", 36.8092, 10.1340),
            new Place("Tunis Medina, Bab Bhar", 36.7990, 10.1781),
            new Place("El Menzah 5", 36.8396, 10.1688),
            new Place("Ariana city centre", 36.8601, 10.1956),
            new Place("Les Berges du Lac 2", 36.8451, 10.2711),
            new Place("La Marsa, Corniche", 36.8782, 10.3247),
            new Place("Carthage, Byrsa hill", 36.8528, 10.3233),
            new Place("Manouba, Den Den", 36.8121, 10.1056),
            new Place("Ben Arous city centre", 36.7531, 10.2189),
            new Place("Ezzahra seafront", 36.7436, 10.3083));

    private ReportIncidentDialog() {
    }

    public static void open(AppContext ctx) {
        TextField title = new TextField();
        title.setPromptText("e.g. Apartment fire, residents trapped");
        ComboBox<IncidentCategory> category = new ComboBox<>(FXCollections.observableArrayList(IncidentCategory.values()));
        category.setValue(IncidentCategory.FIRE);
        category.setButtonCell(categoryCell());
        category.setCellFactory(l -> categoryCell());

        ToggleGroup severityGroup = new ToggleGroup();
        Ui.Segment[] options = new Ui.Segment[Severity.values().length];
        Severity[] order = {Severity.CRITICAL, Severity.HIGH, Severity.MODERATE, Severity.LOW};
        for (int k = 0; k < order.length; k++) {
            Ui.Segment option = new Ui.Segment(order[k].label(), severityGroup, order[k]);
            option.setGraphic(Ui.severitySquare(order[k]));
            option.setContentDisplay(javafx.scene.control.ContentDisplay.LEFT);
            options[k] = option;
            if (order[k] == Severity.HIGH) {
                option.setSelected(true);
            }
        }
        Ui.keepSelection(severityGroup);
        HBox severity = Ui.segmented(options);

        ComboBox<Place> place = new ComboBox<>(FXCollections.observableArrayList(PLACES));
        place.setPromptText("Choose a known location...");
        TextField address = new TextField();
        address.setPromptText("Street, landmark");
        TextField lat = new TextField();
        lat.setPromptText("36.8092");
        TextField lon = new TextField();
        lon.setPromptText("10.1340");
        place.valueProperty().addListener((o, a, p) -> {
            if (p != null) {
                address.setText(p.name());
                lat.setText(String.format(Locale.ROOT, "%.4f", p.lat()));
                lon.setText(String.format(Locale.ROOT, "%.4f", p.lon()));
                invalid(lat, false);
                invalid(lon, false);
            }
        });
        Spinner<Integer> victims = new Spinner<>(0, 10_000, 0);
        victims.setEditable(true);
        TextArea description = new TextArea();
        description.setPromptText("What does the caller report? Hazards, access, people involved...");
        description.setPrefRowCount(3);
        description.setWrapText(true);
        Label error = Ui.wrapped("", "form-error");

        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        ColumnConstraints half = new ColumnConstraints();
        half.setPercentWidth(50);
        half.setHgrow(Priority.ALWAYS);
        form.getColumnConstraints().addAll(half, half);
        int r = 0;
        form.add(field("What happened", title, null), 0, r, 2, 1);
        form.add(field("Category", category, null), 0, ++r);
        form.add(field("Estimated casualties", victims, null), 1, r);
        form.add(field("Severity", severity, "Critical: lives at immediate risk. High: urgent, people involved."), 0, ++r, 2, 1);
        form.add(field("Location", place, null), 0, ++r, 2, 1);
        form.add(field("Address", address, null), 0, ++r, 2, 1);
        form.add(field("Latitude", lat, null), 0, ++r);
        form.add(field("Longitude", lon, null), 1, r);
        form.add(field("Caller report", description, null), 0, ++r, 2, 1);
        form.add(error, 0, ++r, 2, 1);

        Button cancel = Ui.secondary("Cancel", null);
        cancel.setCancelButton(true);
        Button submit = Ui.primary("Report incident", MaterialDesignP.PLUS);
        VBox card = Dialogs.card("Report an incident",
                "Recorded for " + ctx.backend().session().center().name() + " and shared with every center.",
                form, 640, cancel, submit);
        cancel.setOnAction(e -> ctx.shell().closeDialog());
        submit.setOnAction(e -> {
            error.setText("");
            invalid(title, false);
            invalid(lat, false);
            invalid(lon, false);
            NewIncidentRequest request;
            try {
                String t = title.getText() == null ? "" : title.getText().strip();
                if (t.length() < 3) {
                    invalid(title, true);
                    throw new IllegalArgumentException("Describe what happened in a few words (3 characters minimum).");
                }
                double latitude = parse(lat, "latitude");
                double longitude = parse(lon, "longitude");
                Severity sev = (Severity) severityGroup.getSelectedToggle().getUserData();
                request = new NewIncidentRequest(t, category.getValue(), sev, description.getText(),
                        address.getText(), new GeoPoint(latitude, longitude), victims.getValue());
            } catch (IllegalArgumentException | NullPointerException ex) {
                error.setText(ex.getMessage() == null ? "Please complete the form." : ex.getMessage());
                return;
            }
            submit.setDisable(true);
            submit.setText("Reporting...");
            Async.run(() -> ctx.backend().incidents().report(ctx.backend().token(), request), (IncidentDto created) -> {
                ctx.shell().closeDialog();
                ctx.shell().toast(EventLevel.INFO, "Incident reported",
                        created.code() + " is recorded and shared with every center. Choose the teams to send.");
                ctx.shell().navigate("allocation", created.code());
            }, message -> {
                submit.setDisable(false);
                submit.setText("Report incident");
                error.setText(message);
            });
        });
        ctx.shell().showDialog(card);
        title.requestFocus();
    }

    private static void invalid(Control control, boolean invalid) {
        control.pseudoClassStateChanged(Styles.STATE_DANGER, invalid);
    }

    private static double parse(TextField field, String name) {
        try {
            return Double.parseDouble(field.getText().strip().replace(',', '.'));
        } catch (RuntimeException e) {
            invalid(field, true);
            throw new IllegalArgumentException("Enter a valid " + name + ", or choose a known location.");
        }
    }

    private static VBox field(String label, Node input, String hint) {
        VBox box = new VBox(5, Ui.label(label, "form-label"), input);
        if (hint != null) {
            box.getChildren().add(Ui.wrapped(hint, "form-hint"));
        }
        if (input instanceof Region region && !(input instanceof HBox)) {
            region.setMaxWidth(Double.MAX_VALUE);
        }
        return box;
    }

    private static ListCell<IncidentCategory> categoryCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(IncidentCategory item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.label());
                setGraphic(empty || item == null ? null : Ui.icon(Icons.category(item), 16));
            }
        };
    }
}
