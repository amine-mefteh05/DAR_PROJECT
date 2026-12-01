package com.resqnet.console.ui.map;

import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.TeamType;
import com.resqnet.console.ui.Icons;
import com.resqnet.console.ui.Ui;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javax.imageio.ImageIO;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignO;

/**
 * Renders the application's icon glyphs (Ikonli) to PNG data URIs for the Leaflet markers, so that the
 * map and the JavaFX interface share exactly the same icon vocabulary. Must run on the FX thread.
 */
public final class MapIcons {

    private final Map<String, String> dataUris = new LinkedHashMap<>();

    public static MapIcons render() {
        MapIcons icons = new MapIcons();
        for (IncidentCategory category : IncidentCategory.values()) {
            icons.dataUris.put("cat_" + category.name(), toDataUri(Icons.category(category)));
        }
        for (TeamType type : TeamType.values()) {
            icons.dataUris.put("team_" + type.name(), toDataUri(Icons.teamType(type), "#ffffff"));
            // graphite glyph for outlined markers (teams returning to base)
            icons.dataUris.put("team_" + type.name() + "_dark", toDataUri(Icons.teamType(type), "#2b2d31"));
        }
        icons.dataUris.put("center", toDataUri(MaterialDesignO.OFFICE_BUILDING));
        return icons;
    }

    public Map<String, String> asMap() {
        return dataUris;
    }

    private static String toDataUri(Ikon ikon) {
        return toDataUri(ikon, "#ffffff");
    }

    private static String toDataUri(Ikon ikon, String color) {
        FontIcon icon = Ui.icon(ikon, 48);
        // Inline style wins over the theme (user-agent stylesheet), which would impose its own icon colour.
        // Appended, not replaced: Ikonli keeps the icon font in the same inline style.
        String style = icon.getStyle() == null ? "" : icon.getStyle().strip();
        icon.setStyle(style + (style.isEmpty() || style.endsWith(";") ? "" : ";") + " -fx-icon-color: " + color + ";");
        // The icon font is applied through CSS: the node must belong to a scene before the snapshot.
        StackPane holder = new StackPane(icon);
        new Scene(holder, Color.TRANSPARENT);
        holder.applyCss();
        holder.layout();
        SnapshotParameters parameters = new SnapshotParameters();
        parameters.setFill(Color.TRANSPARENT);
        WritableImage image = icon.snapshot(parameters, null);
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        BufferedImage buffered = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        PixelReader reader = image.getPixelReader();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                buffered.setRGB(x, y, reader.getArgb(x, y));
            }
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(buffered, "png", out);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
