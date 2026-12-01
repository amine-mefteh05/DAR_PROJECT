package com.resqnet.console.ui.map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.resqnet.common.dto.CenterDto;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.messaging.JsonCodec;
import com.resqnet.console.ui.Ui;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import javafx.concurrent.Worker;
import javafx.scene.layout.StackPane;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import netscape.javascript.JSObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Emergency map component: Leaflet (bundled locally) running in a JavaFX WebView. The operational
 * picture is pushed as JSON; marker clicks come back through a Java bridge object.
 */
public final class MapView extends StackPane {

    private static final Logger log = LoggerFactory.getLogger(MapView.class);

    private final WebEngine engine;
    private final List<String> pending = new ArrayList<>();
    /** Strong reference required: WebView only keeps a weak reference to bridge objects. */
    private final Bridge bridge = new Bridge();
    private boolean ready;
    private BiConsumer<String, String> onSelect = (kind, code) -> { };

    public MapView(MapIcons icons, boolean offline) {
        getStyleClass().add("map-container");
        WebView web = new WebView();
        web.setContextMenuEnabled(false);
        engine = web.getEngine();
        engine.getLoadWorker().stateProperty().addListener((obs, old, state) -> {
            if (state == Worker.State.SUCCEEDED) {
                JSObject window = (JSObject) engine.executeScript("window");
                window.setMember("bridge", bridge);
                engine.executeScript("ResqMap.init({offline: " + offline + "})");
                engine.executeScript("ResqMap.setIcons(" + json(icons.asMap()) + ")");
                ready = true;
                pending.forEach(engine::executeScript);
                pending.clear();
            } else if (state == Worker.State.FAILED) {
                log.error("Map page failed to load: {}", engine.getLoadWorker().getException());
            }
        });
        engine.load(MapView.class.getResource("/com/resqnet/console/map/map.html").toExternalForm());
        getChildren().add(web);
        widthProperty().addListener((o, a, b) -> call("ResqMap.resize()"));
        heightProperty().addListener((o, a, b) -> call("ResqMap.resize()"));
    }

    public void setOnSelect(BiConsumer<String, String> handler) {
        this.onSelect = handler;
    }

    public void showCenters(List<CenterDto> centers) {
        List<Map<String, Object>> data = new ArrayList<>();
        for (CenterDto c : centers) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", c.code());
            m.put("name", c.name());
            m.put("region", c.region());
            m.put("lat", c.location().latitude());
            m.put("lon", c.location().longitude());
            data.add(m);
        }
        call("ResqMap.setCenters(" + json(data) + ")");
    }

    public void showIncidents(List<IncidentDto> incidents, Map<String, IncidentPriorityDto> priorities) {
        List<Map<String, Object>> data = new ArrayList<>();
        for (IncidentDto i : incidents) {
            if (!i.isActive()) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", i.code());
            m.put("title", i.title());
            m.put("category", i.category().name());
            m.put("severity", i.severity().level());
            m.put("severityLabel", i.severity().label());
            m.put("status", i.status().name());
            m.put("statusLabel", Ui.incidentStatusText(i.status()));
            m.put("lat", i.location().latitude());
            m.put("lon", i.location().longitude());
            m.put("teams", String.join(", ", i.engagedTeams()));
            IncidentPriorityDto p = priorities.get(i.code());
            m.put("rank", p == null ? null : p.rank());
            data.add(m);
        }
        call("ResqMap.setIncidents(" + json(data) + ")");
    }

    public void showTeams(List<TeamDto> teams) {
        List<Map<String, Object>> data = new ArrayList<>();
        for (TeamDto t : teams) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", t.code());
            m.put("name", t.name());
            m.put("type", t.type().name());
            m.put("status", t.status().name());
            m.put("statusLabel", Ui.teamStatusText(t.status()));
            m.put("link", t.link().name());
            m.put("linkLabel", Ui.linkText(t.link()));
            m.put("center", t.centerCode());
            m.put("lat", t.position().latitude());
            m.put("lon", t.position().longitude());
            m.put("incident", t.activeIncidentCode());
            m.put("incLat", t.activeIncidentLocation() == null ? null : t.activeIncidentLocation().latitude());
            m.put("incLon", t.activeIncidentLocation() == null ? null : t.activeIncidentLocation().longitude());
            data.add(m);
        }
        call("ResqMap.setTeams(" + json(data) + ")");
    }

    public void setLayerVisible(String layer, boolean visible) {
        call("ResqMap.setLayer('" + layer + "', " + visible + ")");
    }

    public void focus(String kind, String code) {
        call("ResqMap.focus(" + json(kind) + ", " + json(code) + ")");
    }

    public void fitAll() {
        call("ResqMap.fitAll()");
    }

    private void call(String script) {
        if (ready) {
            engine.executeScript(script);
        } else {
            pending.add(script);
        }
    }

    private static String json(Object value) {
        try {
            return JsonCodec.mapper().writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(e);
        }
    }

    /** Called from JavaScript (on the FX thread). Must be public. */
    public final class Bridge {
        public void onSelect(String kind, String code) {
            onSelect.accept(kind, code);
        }
    }
}
