package com.resqnet.console;

import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.console.service.ConsoleState;
import com.resqnet.console.ui.MainShell;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.util.Duration;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Documentation helper (enabled with -Dresqnet.screenshots=dir): visits every page of the live console
 * and saves a PNG capture of each, used for the README. It only displays real data.
 */
final class ScreenshotTour {

    private static final Logger log = LoggerFactory.getLogger(ScreenshotTour.class);

    private record Step(String page, Object argument, String file, double waitSeconds) {
    }

    private final Scene scene;
    private final MainShell shell;
    private final ConsoleState state;
    private final Path directory;

    ScreenshotTour(Scene scene, MainShell shell, ConsoleState state, Path directory) {
        this.scene = scene;
        this.shell = shell;
        this.state = state;
        this.directory = directory;
    }

    void start() {
        PauseTransition warmUp = new PauseTransition(Duration.seconds(6));
        String livePage = System.getProperty("resqnet.screenshots.live");
        warmUp.setOnFinished(e -> {
            if (livePage != null) {
                shell.navigate(livePage);
                capture(1, Integer.getInteger("resqnet.screenshots.frames", 15));
            } else {
                run(plan(), 0);
            }
        });
        warmUp.play();
    }

    /** Live mode: periodic captures of one page while the system evolves (documentation of live updates). */
    private void capture(int frame, int frames) {
        if (frame > frames) {
            if (Boolean.getBoolean("resqnet.screenshots.exit")) {
                Platform.exit();
            }
            return;
        }
        PauseTransition wait = new PauseTransition(Duration.seconds(4));
        wait.setOnFinished(e -> {
            bringToFront();
            save(String.format("live-%02d.png", frame), scene.snapshot(null));
            capture(frame + 1, frames);
        });
        wait.play();
    }

    private List<Step> plan() {
        // most urgent incident of the operator's own center, so that every action is enabled on the captures
        String center = shellCenter();
        String top = state.incidents.stream().filter(IncidentDto::isActive)
                .filter(i -> center == null || i.centerCode().equals(center))
                .min(Comparator.comparingInt(i -> {
                    IncidentPriorityDto p = state.priorities.get(i.code());
                    return p == null ? 999 : p.rank();
                })).map(IncidentDto::code).orElse(null);
        List<Step> steps = new ArrayList<>();
        steps.add(new Step("overview", null, "01-dashboard.png", 2));
        steps.add(new Step("map", null, "02-live-map.png", 7));
        steps.add(new Step("incidents", top, "03-incidents.png", 3));
        steps.add(new Step("teams", null, "04-teams.png", 2));
        steps.add(new Step("allocation", top, "05-allocation.png", 4));
        steps.add(new Step("centers", null, "06-centers.png", 2));
        steps.add(new Step("monitoring", null, "07-monitoring.png", 3));
        return steps;
    }

    private String shellCenter() {
        return System.getProperty("resqnet.screenshots.center", "TUN");
    }

    private void run(List<Step> steps, int index) {
        if (index >= steps.size()) {
            log.info("Screenshot tour finished: {}", directory.toAbsolutePath());
            if (Boolean.getBoolean("resqnet.screenshots.exit")) {
                Platform.exit();
            }
            return;
        }
        Step step = steps.get(index);
        bringToFront();
        shell.navigate(step.page(), step.argument());
        PauseTransition wait = new PauseTransition(Duration.seconds(step.waitSeconds()));
        wait.setOnFinished(e -> {
            save(step.file(), scene.snapshot(null));
            if (shell.currentContent() instanceof javafx.scene.control.ScrollPane scroll
                    && scroll.getContent().getBoundsInLocal().getHeight() > scroll.getViewportBounds().getHeight() + 20) {
                // full-length capture of scrollable pages
                save(step.file().replace(".png", "-full.png"), scroll.getContent().snapshot(null, null));
            }
            run(steps, index + 1);
        });
        wait.play();
    }

    static void saveScene(Scene scene, Path directory, String file) {
        new ScreenshotTour(scene, null, null, directory).save(file, scene.snapshot(null));
    }

    /** WebKit does not paint hidden windows: keep the console visible and in front while capturing. */
    private void bringToFront() {
        if (scene.getWindow() instanceof javafx.stage.Stage stage) {
            stage.setIconified(false);
            stage.toFront();
        }
    }

    private void save(String file, WritableImage image) {
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        BufferedImage buffered = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        PixelReader reader = image.getPixelReader();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                buffered.setRGB(x, y, reader.getArgb(x, y));
            }
        }
        try {
            Files.createDirectories(directory);
            ImageIO.write(buffered, "png", directory.resolve(file).toFile());
            log.info("Saved {}", directory.resolve(file));
        } catch (IOException e) {
            log.warn("Screenshot {} failed: {}", file, e.getMessage());
        }
    }
}
