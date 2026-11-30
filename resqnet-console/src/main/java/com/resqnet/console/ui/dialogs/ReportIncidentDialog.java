package com.resqnet.console.ui.dialogs;

import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.NewIncidentRequest;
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
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.materialdesign2.MaterialDesignS;

/** Emergency report form. Every field is validated here and again by the server. */
public final class ReportIncidentDialog {

    /** Quick locations of Greater Tunis to fill the form fast during an emergency call. */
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
        category.setMaxWidth(Double.MAX_VALUE);

        ToggleGroup severityGroup = new ToggleGroup();
        HBox severity = new HBox(8);
        for (Severity s : Severity.values()) {
            ToggleButton b = new ToggleButton(s.label());
            b.setUserData(s);
            b.setToggleGroup(severityGroup);
            b.getStyleClass().add("filter-chip");
            b.setGraphic(Ui.dot(s == Severity.CRITICAL ? "lost" : s == Severity.HIGH ? "degraded"
                    : s == Severity.MODERATE ? "degraded" : "online"));
            severity.getChildren().add(b);
            if (s == Severity.HIGH) {
                b.setSelected(true);
            }
        }

        ComboBox<Place> place = new ComboBox<>(FXCollections.observableArrayList(PLACES));
        place.setPromptText("Quick location...");
        place.setMaxWidth(Double.MAX_VALUE);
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
            }
        });
        Spinner<Integer> victims = new Spinner<>(0, 10_000, 0);
        victims.setEditable(true);
        victims.setMaxWidth(Double.MAX_VALUE);
        TextArea description = new TextArea();
        description.setPromptText("What does the caller report? Hazards, access, people involved...");
        description.setPrefRowCount(3);
        description.setWrapText(true);
        Label error = Ui.label("", "form-error");
        error.setWrapText(true);

        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(6);
        ColumnConstraints half = new ColumnConstraints();
        half.setPercentWidth(50);
        half.setHgrow(Priority.ALWAYS);
        form.getColumnConstraints().addAll(half, half);
        int r = 0;
        form.add(field("Title", title), 0, r, 2, 1);
        form.add(field("Category", category), 0, ++r);
        form.add(field("Estimated victims", victims), 1, r);
        form.add(field("Severity", severity), 0, ++r, 2, 1);
        form.add(field("Location", place), 0, ++r, 2, 1);
        form.add(field("Address", address), 0, ++r, 2, 1);
        form.add(field("Latitude", lat), 0, ++r);
        form.add(field("Longitude", lon), 1, r);
        form.add(field("Description", description), 0, ++r, 2, 1);
        form.add(error, 0, ++r, 2, 1);

        Button cancel = Ui.ghost("Cancel", null);
        Button submit = Ui.button("Report emergency", MaterialDesignS.SEND, "btn-emergency");
        VBox card = Dialogs.card("Report an emergency",
                "Recorded for " + ctx.backend().session().center().name() + ", broadcast to every center",
                form, 620, cancel, submit);
        cancel.setOnAction(e -> ctx.shell().closeDialog());
        submit.setOnAction(e -> {
            error.setText("");
            title.getStyleClass().remove("field-invalid");
            NewIncidentRequest request;
            try {
                String t = title.getText() == null ? "" : title.getText().strip();
                if (t.length() < 3) {
                    title.getStyleClass().add("field-invalid");
                    throw new IllegalArgumentException("Give the emergency a short title (3 characters minimum).");
                }
                double latitude = parse(lat.getText(), "latitude");
                double longitude = parse(lon.getText(), "longitude");
                Severity sev = (Severity) severityGroup.getSelectedToggle().getUserData();
                request = new NewIncidentRequest(t, category.getValue(), sev, description.getText(),
                        address.getText(), new GeoPoint(latitude, longitude), victims.getValue());
            } catch (IllegalArgumentException | NullPointerException ex) {
                error.setText(ex.getMessage() == null ? "Please complete the form." : ex.getMessage());
                return;
            }
            submit.setDisable(true);
            Async.run(() -> ctx.backend().incidents().report(ctx.backend().token(), request), (IncidentDto created) -> {
                ctx.shell().closeDialog();
                ctx.shell().toast(com.resqnet.common.model.EventLevel.INFO, "Emergency reported",
                        created.code() + " recorded and broadcast. Asking the decision engine for resources...");
                ctx.shell().navigate("allocation", created.code());
            }, message -> {
                submit.setDisable(false);
                error.setText(message);
            });
        });
        ctx.shell().showDialog(card);
        title.requestFocus();
    }

    private static double parse(String text, String name) {
        try {
            return Double.parseDouble(text.strip().replace(',', '.'));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Enter a valid " + name + " (or pick a quick location).");
        }
    }

    private static VBox field(String label, javafx.scene.Node input) {
        VBox box = new VBox(5, Ui.label(label, "form-label"), input);
        box.setPadding(new Insets(4, 0, 4, 0));
        if (input instanceof javafx.scene.layout.Region region) {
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
