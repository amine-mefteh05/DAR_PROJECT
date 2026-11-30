package com.resqnet.console.ui.dialogs;

import com.resqnet.console.ui.AppContext;
import com.resqnet.console.ui.Ui;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignA;
import org.kordamp.ikonli.materialdesign2.MaterialDesignC;

/** Consistent modal dialogs (shown through the shell's ModalPane). */
public final class Dialogs {

    private Dialogs() {
    }

    /** Dialog card: title + subtitle header, body, and a footer of buttons aligned right. */
    public static VBox card(String title, String subtitle, Node body, double width, Button... buttons) {
        VBox header = Ui.col(4, Ui.label(title, "dialog-title"));
        if (subtitle != null) {
            Label sub = Ui.label(subtitle, "dialog-text");
            header.getChildren().add(sub);
        }
        HBox footer = Ui.row(10, Ui.spacer());
        footer.getChildren().addAll(buttons);
        footer.setAlignment(Pos.CENTER_RIGHT);
        VBox card = new VBox(header, body, footer);
        card.getStyleClass().add("dialog-card");
        card.setPrefWidth(width);
        card.setMaxWidth(width);
        card.setMaxHeight(Region.USE_PREF_SIZE);
        return card;
    }

    /** Confirmation for important actions (dispatch, recall, resolve...). */
    public static void confirm(AppContext ctx, String title, String text, String confirmLabel, boolean danger,
                               Runnable onConfirm) {
        Ikon ikon = danger ? MaterialDesignA.ALERT_OUTLINE : MaterialDesignC.CHECK_CIRCLE_OUTLINE;
        Button cancel = Ui.ghost("Cancel", null);
        Button ok = Ui.button(confirmLabel, ikon, danger ? "btn-danger-ghost" : "btn-primary");
        Label body = Ui.label(text, "dialog-text");
        body.setWrapText(true);
        VBox card = card(title, null, body, 460, cancel, ok);
        cancel.setOnAction(e -> ctx.shell().closeDialog());
        ok.setOnAction(e -> {
            ctx.shell().closeDialog();
            onConfirm.run();
        });
        ok.setDefaultButton(true);
        ctx.shell().showDialog(card);
    }
}
