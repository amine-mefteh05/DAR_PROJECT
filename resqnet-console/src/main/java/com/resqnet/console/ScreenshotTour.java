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
import javafx.stage.Stage;
import javafx.util.Duration;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Documentation and layout-validation helper (enabled with -Dresqnet.screenshots=dir): visits every page of
 * the live console and saves a PNG capture of each. Options:
 * <ul>
 *   <li>-Dresqnet.screenshots.sizes=1200x760,1440x900,1920x1080: repeat the tour at each scene size;</li>
 *   <li>-Dresqnet.screenshots.live=map: periodic captures of one page while the system evolves;</li>
 *   <li>-Dresqnet.screenshots.exit=true: quit when done.</li>
 * </ul>
 * It only displays real data.
 */
final class ScreenshotTour {

    private static final Logger log = LoggerFactory.getLogger(ScreenshotTour.class);

    private record Step(String page, Object argument, String file, double waitSeconds, Runnable before) {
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
                runSizes(sizes(), 0);
            }
        });
        warmUp.play();
    }

    /** Scene sizes requested with -Dresqnet.screenshots.sizes (a single null entry: the current size). */
    static List<int[]> sizes() {
        List<int[]> sizes = new ArrayList<>();
        String spec = System.getProperty("resqnet.screenshots.sizes");
        if (spec != null && !spec.isBlank()) {
            for (String item : spec.split(",")) {
                String[] parts = item.strip().toLowerCase().split("x");
                sizes.add(new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1])});
            }
        }
        if (sizes.isEmpty()) {
            sizes.add(null);
        }
        return sizes;
    }

    static String prefix(int[] size) {
        return size == null ? "" : size[0] + "x" + size[1] + "-";
    }

    /** Resizes the window so that the scene (the captured area) has exactly the requested size. */
    static void resize(Scene scene, int[] size) {
        if (size != null && scene.getWindow() instanceof Stage stage) {
            double frameWidth = stage.getWidth() - scene.getWidth();
            double frameHeight = stage.getHeight() - scene.getHeight();
            stage.setWidth(size[0] + frameWidth);
            stage.setHeight(size[1] + frameHeight);
        }
    }

    /** Sign-in screen at every requested size, then {@code then}. */
    static void captureLogin(Scene scene, Path directory, List<int[]> sizes, int index, Runnable then) {
        if (index >= sizes.size()) {
            then.run();
            return;
        }
        resize(scene, sizes.get(index));
        PauseTransition wait = new PauseTransition(Duration.seconds(1.5));
        wait.setOnFinished(e -> {
            new ScreenshotTour(scene, null, null, directory).save(prefix(sizes.get(index)) + "00-login.png", scene.snapshot(null));
            captureLogin(scene, directory, sizes, index + 1, then);
        });
        wait.play();
    }

    private void runSizes(List<int[]> sizes, int index) {
        if (index >= sizes.size()) {
            log.info("Screenshot tour finished: {}", directory.toAbsolutePath());
            if (Boolean.getBoolean("resqnet.screenshots.exit")) {
                Platform.exit();
            }
            return;
        }
        resize(scene, sizes.get(index));
        run(plan(prefix(sizes.get(index))), 0, () -> runSizes(sizes, index + 1));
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

    private List<Step> plan(String prefix) {
        // most urgent incident of the operator's own center, so that every action is enabled on the captures
        String center = System.getProperty("resqnet.screenshots.center", "TUN");
        String top = state.incidents.stream().filter(IncidentDto::isActive)
                .filter(i -> i.centerCode().equals(center))
                .min(Comparator.comparingInt(i -> {
                    IncidentPriorityDto p = state.priorities.get(i.code());
                    return p == null ? 999 : p.rank();
                })).map(IncidentDto::code).orElse(null);
        List<Step> steps = new ArrayList<>();
        steps.add(new Step("overview", null, prefix + "01-overview.png", 3, null));
        steps.add(new Step("map", top == null ? null : "incident:" + top, prefix + "02-map.png", 6, null));
        steps.add(new Step("incidents", top, prefix + "03-incidents.png", 3, null));
        steps.add(new Step("teams", null, prefix + "04-teams.png", 2, null));
        steps.add(new Step("allocation", top, prefix + "05-allocation.png", 4, null));
        steps.add(new Step("centers", null, prefix + "06-centers.png", 2, null));
        steps.add(new Step("monitoring", null, prefix + "07-monitoring.png", 3, null));
        steps.add(new Step("overview", null, prefix + "08-report-dialog.png", 2, shell::openReportDialog));
        return steps;
    }

    private void run(List<Step> steps, int index, Runnable then) {
        if (index >= steps.size()) {
            shell.closeDialog();
            then.run();
            return;
        }
        Step step = steps.get(index);
        bringToFront();
        shell.closeDialog();
        shell.navigate(step.page(), step.argument());
        if (step.before() != null) {
            step.before().run();
        }
        PauseTransition wait = new PauseTransition(Duration.seconds(step.waitSeconds()));
        wait.setOnFinished(e -> {
            save(step.file(), scene.snapshot(null));
            if (step.before() == null && shell.currentContent() instanceof javafx.scene.control.ScrollPane scroll
                    && scroll.getContent().getBoundsInLocal().getHeight() > scroll.getViewportBounds().getHeight() + 20) {
                // full-length capture of scrollable pages
                save(step.file().replace(".png", "-full.png"), scroll.getContent().snapshot(null, null));
            }
            run(steps, index + 1, then);
        });
        wait.play();
    }

    /** WebKit does not paint hidden windows: keep the console visible and in front while capturing. */
    private void bringToFront() {
        if (scene.getWindow() instanceof Stage stage) {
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
