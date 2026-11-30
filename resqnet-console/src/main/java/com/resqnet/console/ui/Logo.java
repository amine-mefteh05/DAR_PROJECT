package com.resqnet.console.ui;

import javafx.scene.SnapshotParameters;
import javafx.scene.image.Image;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

/** RESQNET mark: a rescue-red rounded square crossed by a heartbeat line. */
public final class Logo {

    private Logo() {
    }

    public static StackPane create(double size) {
        Rectangle square = new Rectangle(size, size);
        square.setArcWidth(size * 0.6);
        square.setArcHeight(size * 0.6);
        square.setFill(new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#ff6a6c")), new Stop(1, Color.web("#d92f32"))));
        SVGPath pulse = new SVGPath();
        pulse.setContent("M3 15 H9 L11.5 9 L15 21 L18 11 L20 15 H27");
        pulse.setFill(Color.TRANSPARENT);
        pulse.setStroke(Color.WHITE);
        pulse.setStrokeWidth(2.4);
        pulse.setStrokeLineCap(StrokeLineCap.ROUND);
        pulse.setStrokeLineJoin(StrokeLineJoin.ROUND);
        double scale = size / 30.0;
        pulse.setScaleX(scale);
        pulse.setScaleY(scale);
        StackPane logo = new StackPane(square, pulse);
        logo.setMinSize(size, size);
        logo.setMaxSize(size, size);
        return logo;
    }

    /** Window icon rendered from the vector mark. */
    public static Image image(double size) {
        SnapshotParameters parameters = new SnapshotParameters();
        parameters.setFill(Color.TRANSPARENT);
        return create(size).snapshot(parameters, null);
    }
}
