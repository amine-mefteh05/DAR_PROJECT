package com.resqnet.console.ui.map;

import com.resqnet.common.dto.CenterDto;
import com.resqnet.common.dto.CenterSnapshot;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.console.service.ConsoleState;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import javafx.animation.PauseTransition;
import javafx.collections.ListChangeListener;
import javafx.collections.MapChangeListener;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

/**
 * The operational map shared by the pages. A WebView is expensive, so one map is created and moved to
 * whichever page shows it (the overview's situation map or the full map page). It follows the console
 * state: incidents, teams and centers are pushed in batches as JMS events and telemetry arrive.
 */
public final class OperationalMap {

    private final ConsoleState state;
    private final MapView view;
    private final PauseTransition debounce = new PauseTransition(Duration.millis(250));
    private final List<Runnable> updateListeners = new ArrayList<>();
    private BiConsumer<String, String> onSelect = (kind, code) -> { };
    private boolean framed;

    public OperationalMap(ConsoleState state, MapIcons icons, boolean offline) {
        this.state = state;
        this.view = new MapView(icons, offline);
        view.setOnSelect((kind, code) -> onSelect.accept(kind, code));
        debounce.setOnFinished(e -> push());
        state.incidents.addListener((ListChangeListener<IncidentDto>) c -> debounce.playFromStart());
        state.priorities.addListener((MapChangeListener<String, IncidentPriorityDto>) c -> debounce.playFromStart());
        state.positionsVersion.addListener((o, a, b) -> debounce.playFromStart());
        state.centers.addListener((ListChangeListener<CenterSnapshot>) c -> view.showCenters(centers()));
        view.showCenters(centers());
        push();
    }

    /**
     * Moves the map into {@code host} (behind the host's other children, which are overlays).
     *
     * @param selection receives marker clicks while the map is shown in this host
     * @param frameAll  whether to frame every incident, team and center once the map has its new size
     */
    public void attach(StackPane host, BiConsumer<String, String> selection, boolean frameAll) {
        onSelect = selection == null ? (kind, code) -> { } : selection;
        if (view.getParent() != host) {
            host.getChildren().add(0, view);
        }
        if (frameAll) {
            later(view::fitAll);
        }
    }

    /** Called after each push of new data to the map (pages refresh their summaries). */
    public void onUpdate(Runnable listener) {
        updateListeners.add(listener);
    }

    public void setLayerVisible(String layer, boolean visible) {
        view.setLayerVisible(layer, visible);
    }

    public void focus(String kind, String code) {
        later(() -> view.focus(kind, code));
    }

    public void fitAll() {
        view.fitAll();
    }

    private void push() {
        view.showIncidents(state.incidents, state.priorities);
        view.showTeams(state.teams);
        if (!framed && !state.teams.isEmpty() && !state.incidents.isEmpty()) {
            view.fitAll(); // frame the whole operational area once the first picture is available
            framed = true;
        }
        updateListeners.forEach(Runnable::run);
    }

    private List<CenterDto> centers() {
        return state.centers.stream().map(CenterSnapshot::center).toList();
    }

    private static void later(Runnable action) {
        PauseTransition wait = new PauseTransition(Duration.millis(250));
        wait.setOnFinished(e -> action.run());
        wait.play();
    }
}
