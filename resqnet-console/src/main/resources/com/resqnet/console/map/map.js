/*
 * RESQNET emergency map (Leaflet inside a JavaFX WebView).
 * Java pushes the operational picture with ResqMap.setIncidents/setTeams/setCenters (JSON);
 * clicks are reported back through window.bridge.onSelect(kind, code).
 *
 * Marker vocabulary (same meanings as the rest of the console):
 *   incidents  circle, filled by severity (red critical, amber high, ochre moderate, grey low);
 *              dashed ring = awaiting dispatch (no team yet); small black tag = priority rank
 *   teams      rounded square, filled by state (green available, graphite committed, outlined returning,
 *              light grey out of service, red signal lost)
 *   centers    black square with the center code
 */
(function () {
  'use strict';

  var map, tiles;
  var icons = {};
  var layers = {
    incidents: L.layerGroup(),
    teams: L.layerGroup(),
    centers: L.layerGroup(),
    routes: L.layerGroup()
  };
  var markers = { incidents: {}, teams: {}, centers: {} };
  var routes = {};
  var selected = null;
  var offline = false;
  var tileStats = { loaded: 0, errors: 0 };

  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }

  function notify(kind, code) {
    if (window.bridge && window.bridge.onSelect) {
      window.bridge.onSelect(kind, code);
    }
  }

  /* Offline fallback: a coordinate grid drawn per tile, so it pans and zooms with the map. */
  var GridLayer = L.GridLayer.extend({
    createTile: function () {
      var tile = document.createElement('canvas');
      var size = this.getTileSize();
      tile.width = size.x;
      tile.height = size.y;
      var ctx = tile.getContext('2d');
      ctx.fillStyle = '#efece6';
      ctx.fillRect(0, 0, size.x, size.y);
      ctx.strokeStyle = 'rgba(27, 28, 30, 0.08)';
      ctx.lineWidth = 1;
      ctx.strokeRect(0.5, 0.5, size.x - 1, size.y - 1);
      ctx.strokeStyle = 'rgba(27, 28, 30, 0.04)';
      ctx.beginPath();
      ctx.moveTo(size.x / 2, 0);
      ctx.lineTo(size.x / 2, size.y);
      ctx.moveTo(0, size.y / 2);
      ctx.lineTo(size.x, size.y / 2);
      ctx.stroke();
      return tile;
    }
  });

  function goOffline() {
    if (offline) { return; }
    offline = true;
    if (tiles) { map.removeLayer(tiles); }
    new GridLayer().addTo(map);
    document.getElementById('offline-banner').classList.remove('hidden');
  }

  function updateZoomClass() {
    // Unit codes are only shown when zoomed in, so that units based close together stay readable.
    map.getContainer().classList.toggle('zoomed-out', map.getZoom() < 13);
  }

  function init(options) {
    map = L.map('map', { zoomControl: true, attributionControl: true, preferCanvas: false, maxZoom: 16 })
      .setView([36.818, 10.195], 12);
    map.zoomControl.setPosition('bottomright');
    // Warm tint between the base tiles and the labels, so that the basemap sits on the console's paper tone.
    // (A translucent layer, not a CSS filter: filtered layers are composited at 1x by WebView on HiDPI screens.)
    map.createPane('tint');
    map.getPane('tint').style.zIndex = 250;
    map.getPane('tint').style.pointerEvents = 'none';
    var tint = document.createElement('div');
    tint.className = 'tint-layer';
    map.getPane('tint').appendChild(tint);
    map.createPane('labels');
    map.getPane('labels').style.zIndex = 350;
    map.getPane('labels').style.pointerEvents = 'none';
    map.on('zoomend', updateZoomClass);
    updateZoomClass();
    if (options && options.offline) {
      goOffline();
    } else {
      // Esri World Light Gray Canvas (no API key required): a quiet basemap that leaves colour to the markers.
      var loaded = 0;
      tiles = L.tileLayer('https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Base/MapServer/tile/{z}/{y}/{x}', {
        maxZoom: 16,
        attribution: 'Tiles &copy; Esri &mdash; Esri, HERE, Garmin, &copy; OpenStreetMap contributors'
      }).addTo(map);
      L.tileLayer('https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Reference/MapServer/tile/{z}/{y}/{x}', {
        maxZoom: 16,
        pane: 'labels'
      }).addTo(map);
      tiles.on('tileload', function () { loaded++; tileStats.loaded++; });
      tiles.on('tileerror', function () { tileStats.errors++; });
      setTimeout(function () { if (loaded === 0) { goOffline(); } }, 6000);
    }
    Object.keys(layers).forEach(function (k) { layers[k].addTo(map); });
    map.on('click', function () { setSelected(null); notify('none', ''); });
    // Smooth unit movement uses CSS transitions; suspend them while Leaflet re-projects markers on zoom.
    map.on('zoomstart', function () { map.getContainer().classList.add('no-anim'); });
    map.on('zoomend', function () {
      setTimeout(function () { map.getContainer().classList.remove('no-anim'); }, 120);
    });
  }

  function setIcons(map_) { icons = map_; }

  function img(key) {
    return icons[key] ? '<img src="' + icons[key] + '">' : '';
  }

  /* ---------------------------------------------------------- centers */

  function setCenters(list) {
    layers.centers.clearLayers();
    markers.centers = {};
    list.forEach(function (c) {
      var html = '<div class="center"><div class="center-box">' + img('center') + '</div>' +
        '<div class="center-code">' + esc(c.code) + '</div></div>';
      var m = L.marker([c.lat, c.lon], {
        icon: L.divIcon({ html: html, className: '', iconSize: [40, 46], iconAnchor: [20, 14] }),
        zIndexOffset: -500
      }).bindTooltip('<b>' + esc(c.name) + '</b><br><span class="muted">Coordination center, ' + esc(c.region) + '</span>',
        { className: 'rq-tip', direction: 'top', offset: [0, -16] });
      m.on('click', function () { notify('center', c.code); });
      m.addTo(layers.centers);
      markers.centers[c.code] = m;
    });
  }

  /* ---------------------------------------------------------- incidents */

  function incidentHtml(i, isSelected) {
    var awaiting = i.status === 'REPORTED' ? ' awaiting' : '';
    var rank = i.rank ? '<div class="inc-rank">' + i.rank + '</div>' : '';
    return '<div class="inc sev' + i.severity + awaiting + (isSelected ? ' selected' : '') + '">' +
      '<div class="inc-ring"></div><div class="inc-core">' + img('cat_' + i.category) + '</div>' + rank + '</div>';
  }

  function incidentTip(i) {
    return '<b>' + esc(i.title) + '</b><br>' + esc(i.code) + ' &middot; ' + esc(i.severityLabel) + ' severity' +
      '<br><span class="muted">' + esc(i.statusLabel) + (i.teams ? ' &middot; ' + esc(i.teams) : '') + '</span>';
  }

  function setIncidents(list) {
    var seen = {};
    list.forEach(function (i) {
      seen[i.code] = true;
      var isSelected = selected && selected.kind === 'incident' && selected.code === i.code;
      var icon = L.divIcon({ html: incidentHtml(i, isSelected), className: '', iconSize: [34, 34], iconAnchor: [17, 17] });
      var m = markers.incidents[i.code];
      if (!m) {
        m = L.marker([i.lat, i.lon], { icon: icon, zIndexOffset: 500 });
        m.on('click', function (e) { L.DomEvent.stopPropagation(e); select('incident', i.code); notify('incident', i.code); });
        m.addTo(layers.incidents);
        markers.incidents[i.code] = m;
      } else {
        m.setIcon(icon);
        m.setLatLng([i.lat, i.lon]);
      }
      m.unbindTooltip();
      m.bindTooltip(incidentTip(i), { className: 'rq-tip', direction: 'top', offset: [0, -16] });
    });
    Object.keys(markers.incidents).forEach(function (code) {
      if (!seen[code]) {
        layers.incidents.removeLayer(markers.incidents[code]);
        delete markers.incidents[code];
      }
    });
  }

  /* ---------------------------------------------------------- teams */

  function teamHtml(t, isSelected) {
    return '<div class="unit st-' + t.status + (t.link === 'LOST' ? ' lost' : '') + (isSelected ? ' selected' : '') + '">' +
      '<div class="unit-box">' + img('team_' + t.type + (t.status === 'RETURNING' && t.link !== 'LOST' ? '_dark' : '')) + '</div><div class="unit-code">' + esc(t.code) + '</div></div>';
  }

  function teamTip(t) {
    return '<b>' + esc(t.code) + '</b> &middot; ' + esc(t.name) + '<br>' + esc(t.statusLabel) +
      (t.incident ? ' &rarr; ' + esc(t.incident) : '') + '<br><span class="muted">Radio: ' + esc(t.linkLabel) +
      ' &middot; ' + esc(t.center) + '</span>';
  }

  function setTeams(list) {
    var seen = {};
    list.forEach(function (t) {
      seen[t.code] = true;
      var isSelected = selected && selected.kind === 'team' && selected.code === t.code;
      var icon = L.divIcon({ html: teamHtml(t, isSelected), className: 'unit-marker', iconSize: [44, 40], iconAnchor: [22, 12] });
      var m = markers.teams[t.code];
      if (!m) {
        m = L.marker([t.lat, t.lon], { icon: icon, zIndexOffset: 1000 });
        m.on('click', function (e) { L.DomEvent.stopPropagation(e); select('team', t.code); notify('team', t.code); });
        m.addTo(layers.teams);
        markers.teams[t.code] = m;
      } else {
        m.setIcon(icon);
        m.setLatLng([t.lat, t.lon]);
      }
      m.unbindTooltip();
      m.bindTooltip(teamTip(t), { className: 'rq-tip', direction: 'top', offset: [0, -12] });

      var route = routes[t.code];
      if (t.status === 'EN_ROUTE' && t.incLat != null) {
        var path = [[t.lat, t.lon], [t.incLat, t.incLon]];
        if (!route) {
          route = L.polyline(path, { color: '#2b2d31', weight: 2, opacity: 0.85, dashArray: '5 6', interactive: false })
            .addTo(layers.routes);
          routes[t.code] = route;
        } else {
          route.setLatLngs(path);
        }
      } else if (route) {
        layers.routes.removeLayer(route);
        delete routes[t.code];
      }
    });
    Object.keys(markers.teams).forEach(function (code) {
      if (!seen[code]) {
        layers.teams.removeLayer(markers.teams[code]);
        delete markers.teams[code];
      }
    });
  }

  /* ---------------------------------------------------------- selection / layers */

  function setSelected(sel) {
    selected = sel;
  }

  /* Marks the selected marker immediately (the next data push keeps the state). */
  function select(kind, code) {
    var previous = selected;
    setSelected({ kind: kind, code: code });
    [previous, selected].forEach(function (s) {
      if (!s) { return; }
      var group = s.kind === 'incident' ? markers.incidents : s.kind === 'team' ? markers.teams : null;
      var m = group && group[s.code];
      if (m && m._icon) {
        var el = m._icon.firstChild;
        if (el) { el.classList.toggle('selected', s === selected); }
      }
    });
  }

  function focus(kind, code) {
    var group = kind === 'incident' ? markers.incidents : kind === 'team' ? markers.teams : markers.centers;
    var m = group[code];
    select(kind, code);
    if (m) {
      map.flyTo(m.getLatLng(), Math.max(map.getZoom(), 14), { duration: 0.6 });
    }
  }

  function setLayer(name, visible) {
    var layer = layers[name];
    if (!layer) { return; }
    if (visible && !map.hasLayer(layer)) { layer.addTo(map); }
    if (!visible && map.hasLayer(layer)) { map.removeLayer(layer); }
  }

  function fitAll() {
    var points = [];
    ['incidents', 'teams', 'centers'].forEach(function (k) {
      Object.keys(markers[k]).forEach(function (code) { points.push(markers[k][code].getLatLng()); });
    });
    if (points.length) {
      map.invalidateSize();
      map.fitBounds(L.latLngBounds(points).pad(0.08), { maxZoom: 14 });
    }
  }

  function resize() {
    if (map) { map.invalidateSize(); }
  }

  window.ResqMap = {
    init: init, setIcons: setIcons, setCenters: setCenters, setIncidents: setIncidents, setTeams: setTeams,
    setLayer: setLayer, focus: focus, fitAll: fitAll, resize: resize, isOffline: function () { return offline; },
    tileStats: function () { return JSON.stringify(tileStats) + ' zoom=' + map.getZoom() + ' offline=' + offline; }
  };
})();
