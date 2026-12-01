package com.resqnet.console.ui;

import javafx.scene.SnapshotParameters;
import javafx.scene.image.Image;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

/**
 * RESQNET mark: a square holding an open cross, four arms converging on one point (several services
 * coordinated on one incident). Monochrome on purpose: colour is reserved for operational meaning.
 */
public final class Logo {

    private Logo() {
    }

    /** @param onDark true on the charcoal navigation (light mark), false on light surfaces (dark mark) */
    public static StackPane create(double size, boolean onDark) {
        Rectangle square = new Rectangle(size, size);
        square.setArcWidth(size * 0.2);
        square.setArcHeight(size * 0.2);
        square.setFill(Color.web(onDark ? "#ece9e2" : "#1b1c1e"));
        Color ink = Color.web(onDark ? "#1d1e21" : "#ffffff");
        double thickness = size * 0.15;
        double arm = size * 0.21;
        double offset = size * 0.09 + arm / 2;
        StackPane mark = new StackPane(square,
                arm(thickness, arm, 0, -offset, ink), arm(thickness, arm, 0, offset, ink),
                arm(arm, thickness, -offset, 0, ink), arm(arm, thickness, offset, 0, ink));
        mark.setMinSize(size, size);
        mark.setMaxSize(size, size);
        return mark;
    }

    private static Rectangle arm(double width, double height, double dx, double dy, Color fill) {
        Rectangle r = new Rectangle(width, height, fill);
        r.setTranslateX(dx);
        r.setTranslateY(dy);
        return r;
    }

    /** Window icon rendered from the vector mark. */
    public static Image image(double size) {
        SnapshotParameters parameters = new SnapshotParameters();
        parameters.setFill(Color.TRANSPARENT);
        return create(size, false).snapshot(parameters, null);
    }
}
