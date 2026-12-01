package com.resqnet.console.ui.dialogs;

import com.resqnet.console.ui.AppContext;
import com.resqnet.console.ui.Ui;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Modal dialogs of the design system (shown through the shell's modal pane). */
public final class Dialogs {

    private Dialogs() {
    }

    /** Dialog: header (title, optional description), body, and a footer of actions aligned right. */
    public static VBox card(String title, String description, Node body, double width, Button... buttons) {
        VBox header = Ui.col(4, Ui.wrapped(title, "dialog-title"));
        if (description != null) {
            header.getChildren().add(Ui.wrapped(description, "dialog-text"));
        }
        header.getStyleClass().add("dialog-header");
        VBox content = new VBox(body);
        content.getStyleClass().add("dialog-body");
        HBox footer = Ui.row(8, Ui.spacer());
        footer.getChildren().addAll(buttons);
        footer.setAlignment(Pos.CENTER_RIGHT);
        footer.getStyleClass().add("dialog-footer");
        VBox card = new VBox(header, content, footer);
        card.getStyleClass().add("dialog");
        card.setPrefWidth(width);
        card.setMaxWidth(width);
        card.setMaxHeight(Region.USE_PREF_SIZE);
        return card;
    }

    /**
     * Confirmation of an important action. {@code destructive} actions (recall, decline, simulated failure)
     * get a red confirmation button; the others the primary one.
     */
    public static void confirm(AppContext ctx, String title, String text, String confirmLabel, boolean destructive,
                               Runnable onConfirm) {
        Button cancel = Ui.secondary("Cancel", null);
        Button ok = destructive ? Ui.dangerPrimary(confirmLabel, null) : Ui.primary(confirmLabel, null);
        VBox card = card(title, null, Ui.wrapped(text, "dialog-text"), 460, cancel, ok);
        cancel.setOnAction(e -> ctx.shell().closeDialog());
        cancel.setCancelButton(true);
        ok.setOnAction(e -> {
            ctx.shell().closeDialog();
            onConfirm.run();
        });
        ok.setDefaultButton(true);
        ctx.shell().showDialog(card);
    }
}
