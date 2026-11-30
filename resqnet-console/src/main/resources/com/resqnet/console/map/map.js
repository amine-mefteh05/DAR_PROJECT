/*
 * RESQNET emergency map (Leaflet inside a JavaFX WebView).
 * Java pushes the operational picture with ResqMap.setIncidents/setTeams/setCenters (JSON);
 * clicks are reported back through window.bridge.onSelect(kind, code).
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
      ctx.fillStyle = '#0d1527';
      ctx.fillRect(0, 0, size.x, size.y);
      ctx.strokeStyle = 'rgba(76, 141, 255, 0.10)';
      ctx.lineWidth = 1;
      ctx.strokeRect(0.5, 0.5, size.x - 1, size.y - 1);
      ctx.strokeStyle = 'rgba(76, 141, 255, 0.05)';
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
    // Unit code labels are only shown when zoomed in, so that units based close together stay readable.
    map.getContainer().classList.toggle('zoomed-out', map.getZoom() < 13);
  }

  function init(options) {
    map = L.map('map', { zoomControl: true, attributionControl: true, preferCanvas: false, maxZoom: 16 })
      .setView([36.818, 10.195], 12);
    map.zoomControl.setPosition('bottomright');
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
      // Esri World Dark Gray Canvas (no API key required), tinted towards the console palette (tint pane).
      var loaded = 0;
      tiles = L.tileLayer('https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/{z}/{y}/{x}', {
        maxZoom: 16,
        attribution: 'Tiles &copy; Esri &mdash; Esri, HERE, Garmin, &copy; OpenStreetMap contributors'
      }).addTo(map);
      L.tileLayer('https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Reference/MapServer/tile/{z}/{y}/{x}', {
        maxZoom: 16,
        pane: 'labels'
      }).addTo(map);
      tiles.on('tileload', function () { loaded++; tileStats.loaded++; });
      tiles.on('tileerror', function () { tileStats.errors++; });
      setTimeout(function () { if (loaded === 0) { goOffline(); } }, 6000);
    }
    Object.keys(layers).forEach(function (k) { layers[k].addTo(map); });
    map.on('click', function () { setSelected(null); notify('none', ''); });
    // Smooth team movement uses CSS transitions; suspend them while Leaflet re-projects markers on zoom.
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
        icon: L.divIcon({ html: html, className: '', iconSize: [40, 48], iconAnchor: [20, 17] }),
        zIndexOffset: -500
      }).bindTooltip('<b>' + esc(c.name) + '</b><br><span class="muted">' + esc(c.region) + ' coordination center</span>',
        { className: 'rq-tip', direction: 'top', offset: [0, -18] });
      m.on('click', function () { notify('center', c.code); });
      m.addTo(layers.centers);
      markers.centers[c.code] = m;
    });
  }

  /* ---------------------------------------------------------- incidents */

  function incidentHtml(i, isSelected) {
    var attention = (i.status === 'REPORTED' || i.severity >= 4) ? ' attention' : '';
    var rank = i.rank ? '<div class="inc-rank">' + i.rank + '</div>' : '';
    return '<div class="inc sev' + i.severity + attention + (isSelected ? ' selected' : '') + '">' +
      '<div class="inc-ring"></div><div class="inc-core">' + img('cat_' + i.category) + '</div>' + rank + '</div>';
  }

  function incidentTip(i) {
    return '<b>' + esc(i.code) + '</b> &middot; ' + esc(i.severityLabel) + '<br>' + esc(i.title) +
      '<br><span class="muted">' + esc(i.statusLabel) + (i.teams ? ' &middot; ' + esc(i.teams) : ' &middot; no team engaged') + '</span>';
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
        m.on('click', function (e) { L.DomEvent.stopPropagation(e); setSelected({ kind: 'incident', code: i.code }); notify('incident', i.code); });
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
    return '<div class="team st-' + t.status + (t.link === 'LOST' ? ' lost' : '') + (isSelected ? ' selected' : '') + '">' +
      '<div class="team-box">' + img('team_' + t.type) + '</div><div class="team-code">' + esc(t.code) + '</div></div>';
  }

  function teamTip(t) {
    return '<b>' + esc(t.code) + '</b> &middot; ' + esc(t.name) + '<br>' + esc(t.statusLabel) +
      (t.incident ? ' &rarr; ' + esc(t.incident) : '') + '<br><span class="muted">' + esc(t.linkLabel) + ' &middot; ' + esc(t.center) + '</span>';
  }

  function setTeams(list) {
    var seen = {};
    list.forEach(function (t) {
      seen[t.code] = true;
      var isSelected = selected && selected.kind === 'team' && selected.code === t.code;
      var icon = L.divIcon({ html: teamHtml(t, isSelected), className: 'team-marker', iconSize: [44, 40], iconAnchor: [22, 13] });
      var m = markers.teams[t.code];
      if (!m) {
        m = L.marker([t.lat, t.lon], { icon: icon, zIndexOffset: 1000 });
        m.on('click', function (e) { L.DomEvent.stopPropagation(e); setSelected({ kind: 'team', code: t.code }); notify('team', t.code); });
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
          route = L.polyline(path, { color: '#4c8dff', weight: 2.5, opacity: 0.9, className: 'route-enroute' }).addTo(layers.routes);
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

  function focus(kind, code) {
    var group = kind === 'incident' ? markers.incidents : kind === 'team' ? markers.teams : markers.centers;
    var m = group[code];
    setSelected({ kind: kind, code: code });
    if (m) {
      map.flyTo(m.getLatLng(), Math.max(map.getZoom(), 14), { duration: 0.8 });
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
      map.fitBounds(L.latLngBounds(points).pad(0.12), { maxZoom: 14 });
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
