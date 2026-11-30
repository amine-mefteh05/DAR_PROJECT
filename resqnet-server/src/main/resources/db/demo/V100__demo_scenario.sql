-- Demo scenario, loaded only when resqnet.db.demo-data=true (separate Flyway location).
-- All times are relative to now(): the operational picture looks current whenever the database is created.

INSERT INTO incident (code, title, category, severity, status, description, address, latitude, longitude,
                      estimated_victims, center_id, reported_by, reported_at, updated_at, resolved_at)
SELECT 'INC-' || to_char(now(), 'YYYY') || '-' || v.num, v.title, v.category, v.severity, v.status, v.description,
       v.address, v.lat, v.lon, v.victims, c.id, v.reported_by, now() - v.reported_ago, now() - v.updated_ago,
       now() - v.resolved_ago
FROM (VALUES
    ('0090', 'Elderly person unconscious at home', 'MEDICAL_EMERGENCY', 2, 'CLOSED',
     'Neighbour called, person breathing but unresponsive.', 'Cite Ennasr 2, Ariana', 36.8600, 10.1600, 1,
     'ARI', 'ariana.dispatch', interval '21 hours', interval '20 hours', interval '20 hours 20 minutes'),
    ('0091', 'Collision between bus and taxi', 'ROAD_ACCIDENT', 2, 'CLOSED',
     'Two light injuries, traffic blocked on one lane.', 'Avenue de France, Tunis', 36.7990, 10.1800, 2,
     'TUN', 'tunis.dispatch', interval '18 hours', interval '17 hours', interval '17 hours 15 minutes'),
    ('0092', 'Kitchen fire in apartment block', 'FIRE', 2, 'CLOSED',
     'Fire contained to one apartment, residents evacuated.', 'El Omrane, Tunis', 36.8280, 10.1560, 0,
     'TUN', 'tunis.dispatch', interval '15 hours', interval '14 hours', interval '14 hours 10 minutes'),
    ('0093', 'Worker fall on construction site', 'MEDICAL_EMERGENCY', 3, 'CLOSED',
     'Fall from scaffolding, suspected fractures.', 'Zone industrielle, Ben Arous', 36.7500, 10.2200, 1,
     'BEN', 'benarous.dispatch', interval '12 hours', interval '11 hours', interval '11 hours 20 minutes'),
    ('0094', 'Flooded street after storm drain overflow', 'FLOOD', 2, 'RESOLVED',
     'Water level 40 cm, two cars stuck.', 'Ezzahra seafront', 36.7440, 10.3080, 0,
     'BEN', 'benarous.dispatch', interval '9 hours', interval '8 hours', interval '8 hours'),
    ('0095', 'Motorcycle accident on coastal road', 'ROAD_ACCIDENT', 3, 'CLOSED',
     'Rider injured, conscious.', 'Route de La Marsa', 36.8650, 10.2700, 1,
     'ARI', 'ariana.dispatch', interval '7 hours', interval '6 hours', interval '6 hours 15 minutes'),
    ('0096', 'Severe asthma attack', 'MEDICAL_EMERGENCY', 2, 'CLOSED',
     'Child with breathing difficulties.', 'Le Bardo', 36.8100, 10.1380, 1,
     'TUN', 'tunis.dispatch', interval '5 hours', interval '4 hours 30 minutes', interval '4 hours 40 minutes'),
    ('0097', 'Brush fire near railway line', 'FIRE', 2, 'CLOSED',
     'Dry vegetation burning along 200 m.', 'Megrine', 36.7700, 10.2350, 0,
     'BEN', 'benarous.dispatch', interval '4 hours', interval '3 hours', interval '3 hours 15 minutes'),
    ('0098', 'Vehicle fire in car park', 'FIRE', 1, 'RESOLVED',
     'Car engine fire, no injuries.', 'Les Berges du Lac', 36.8352, 10.2337, 0,
     'TUN', 'tunis.dispatch', interval '3 hours', interval '2 hours', interval '2 hours'),
    ('0099', 'Minor road accident, no injuries', 'ROAD_ACCIDENT', 1, 'CLOSED',
     'Material damage only.', 'Rades', 36.7730, 10.2690, 0,
     'BEN', 'benarous.dispatch', interval '2 hours 30 minutes', interval '1 hour', interval '1 hour 30 minutes'),
    ('0100', 'Smoke reported from residential building', 'OTHER', 1, 'CANCELLED',
     'Caller confirmed a barbecue, false alarm.', 'Le Kram', 36.8330, 10.3160, 0,
     'TUN', 'tunis.dispatch', interval '70 minutes', interval '62 minutes', interval '62 minutes'),
    ('0101', 'Warehouse fire with heavy smoke', 'FIRE', 4, 'ON_SCENE',
     'Fire in a textile warehouse, toxic smoke drifting towards the motorway. Three workers missing.',
     'Charguia 1 industrial zone', 36.8381, 10.2052, 3,
     'ARI', 'ariana.dispatch', interval '38 minutes', interval '20 minutes', NULL::interval),
    ('0102', 'Multi-vehicle collision on A1 motorway', 'ROAD_ACCIDENT', 3, 'ON_SCENE',
     'Four vehicles involved, two people trapped.', 'A1 motorway, Megrine exit', 36.7690, 10.2330, 5,
     'BEN', 'benarous.dispatch', interval '22 minutes', interval '12 minutes', NULL::interval),
    ('0103', 'Flash flooding in residential underpass', 'FLOOD', 2, 'REPORTED',
     'Underpass flooded, one car stuck, occupants out.', 'Ettadhamen underpass', 36.8378, 10.1014, 0,
     'ARI', 'ariana.dispatch', interval '15 minutes', interval '15 minutes', NULL::interval),
    ('0104', 'Gas leak at port fuel depot', 'HAZMAT', 3, 'REPORTED',
     'Strong smell of gas reported by dockers near tank 4.', 'La Goulette port', 36.8146, 10.2978, 0,
     'TUN', 'tunis.dispatch', interval '9 minutes', interval '9 minutes', NULL::interval),
    ('0105', 'Cardiac arrest in the Medina souk', 'MEDICAL_EMERGENCY', 3, 'REPORTED',
     'Man collapsed, bystander performing CPR.', 'Souk El Attarine, Medina', 36.7986, 10.1706, 1,
     'TUN', 'tunis.dispatch', interval '4 minutes', interval '4 minutes', NULL::interval),
    ('0106', 'Storm damage: partial roof collapse', 'NATURAL_DISASTER', 2, 'DISPATCHED',
     'Roof of a small building partially collapsed after strong winds.', 'El Menzah 6', 36.8477, 10.1735, 2,
     'ARI', 'ariana.dispatch', interval '31 minutes', interval '6 minutes', NULL::interval)
) AS v (num, title, category, severity, status, description, address, lat, lon, victims, center_code,
        reported_by, reported_ago, updated_ago, resolved_ago)
JOIN coordination_center c ON c.code = v.center_code;

SELECT setval('incident_number_seq', 106);

INSERT INTO assignment (incident_id, team_id, status, assigned_by, assigning_center_id, mutual_aid, engine_score,
                        engine_rationale, distance_km, eta_minutes, assigned_at, arrived_at, closed_at)
SELECT i.id, t.id, v.status, v.assigned_by, c.id, false, v.score, v.rationale, v.km, v.eta,
       now() - v.assigned_ago, now() - v.arrived_ago, now() - v.closed_ago
FROM (VALUES
    ('0090', 'AMB-03', 'COMPLETED', 'ariana.dispatch', 'ARI', 86.1, 'Ambulance (specialised unit); ETA 6 min for 3.4 km',
     3.4, 5.2, interval '20 hours 58 minutes', interval '20 hours 51 minutes', interval '20 hours 20 minutes'),
    ('0091', 'AMB-01', 'COMPLETED', 'tunis.dispatch', 'TUN', 88.4, 'Ambulance (specialised unit); ETA 3 min for 1.8 km',
     1.8, 3.5, interval '17 hours 58 minutes', interval '17 hours 53 minutes', interval '17 hours 15 minutes'),
    ('0091', 'POL-01', 'COMPLETED', 'tunis.dispatch', 'TUN', 71.0, 'Police unit (suitable support unit); ETA 2 min for 1.2 km',
     1.2, 2.7, interval '17 hours 57 minutes', interval '17 hours 52 minutes', interval '17 hours 15 minutes'),
    ('0092', 'FIR-01', 'COMPLETED', 'tunis.dispatch', 'TUN', 90.2, 'Fire brigade (specialised unit); ETA 5 min for 3.9 km',
     3.9, 6.7, interval '14 hours 58 minutes', interval '14 hours 51 minutes', interval '14 hours 10 minutes'),
    ('0093', 'AMB-05', 'COMPLETED', 'benarous.dispatch', 'BEN', 89.7, 'Ambulance (specialised unit); ETA 2 min for 0.9 km',
     0.9, 2.5, interval '11 hours 59 minutes', interval '11 hours 55 minutes', interval '11 hours 20 minutes'),
    ('0094', 'FIR-04', 'COMPLETED', 'benarous.dispatch', 'BEN', 63.5, 'Fire brigade (suitable support unit); ETA 11 min for 7.2 km',
     7.2, 11.1, interval '8 hours 58 minutes', interval '8 hours 46 minutes', interval '8 hours'),
    ('0095', 'AMB-04', 'COMPLETED', 'ariana.dispatch', 'ARI', 82.3, 'Ambulance (specialised unit); ETA 8 min for 6.1 km',
     6.1, 8.2, interval '6 hours 58 minutes', interval '6 hours 49 minutes', interval '6 hours 15 minutes'),
    ('0096', 'AMB-02', 'COMPLETED', 'tunis.dispatch', 'TUN', 85.0, 'Ambulance (specialised unit); ETA 6 min for 4.6 km',
     4.6, 6.5, interval '4 hours 58 minutes', interval '4 hours 51 minutes', interval '4 hours 40 minutes'),
    ('0097', 'FIR-04', 'COMPLETED', 'benarous.dispatch', 'BEN', 88.9, 'Fire brigade (specialised unit); ETA 4 min for 2.0 km',
     2.0, 4.2, interval '3 hours 58 minutes', interval '3 hours 53 minutes', interval '3 hours 15 minutes'),
    ('0098', 'FIR-02', 'COMPLETED', 'tunis.dispatch', 'TUN', 79.6, 'Fire brigade (specialised unit); ETA 9 min for 7.0 km',
     7.0, 10.8, interval '2 hours 58 minutes', interval '2 hours 48 minutes', interval '2 hours'),
    ('0099', 'POL-03', 'COMPLETED', 'benarous.dispatch', 'BEN', 74.4, 'Police unit (suitable support unit); ETA 5 min for 4.1 km',
     4.1, 5.6, interval '2 hours 28 minutes', interval '2 hours 22 minutes', interval '1 hour 30 minutes'),
    ('0101', 'FIR-03', 'ON_SCENE', 'ariana.dispatch', 'ARI', 91.3, 'Fire brigade (specialised unit); ETA 5 min for 3.6 km',
     3.6, 6.3, interval '36 minutes', interval '29 minutes', NULL::interval),
    ('0101', 'AMB-03', 'DISPATCHED', 'ariana.dispatch', 'ARI', 77.8, 'Ambulance (suitable support unit); ETA 6 min for 4.6 km',
     4.6, 6.5, interval '3 minutes', NULL::interval, NULL::interval),
    ('0102', 'AMB-05', 'ON_SCENE', 'benarous.dispatch', 'BEN', 92.6, 'Ambulance (specialised unit); ETA 4 min for 2.8 km',
     2.8, 4.5, interval '20 minutes', interval '15 minutes', NULL::interval),
    ('0102', 'POL-03', 'ON_SCENE', 'benarous.dispatch', 'BEN', 84.0, 'Police unit (suitable support unit); ETA 2 min for 1.0 km',
     1.0, 2.5, interval '19 minutes', interval '16 minutes', NULL::interval),
    ('0106', 'SAR-02', 'DISPATCHED', 'ariana.dispatch', 'ARI', 88.1, 'Search & rescue (specialised unit); ETA 7 min for 5.1 km',
     5.1, 8.3, interval '6 minutes', NULL::interval, NULL::interval)
) AS v (num, team, status, assigned_by, center_code, score, rationale, km, eta, assigned_ago, arrived_ago, closed_ago)
JOIN incident i ON i.code = 'INC-' || to_char(now(), 'YYYY') || '-' || v.num
JOIN rescue_team t ON t.code = v.team
JOIN coordination_center c ON c.code = v.center_code;

-- Teams engaged in the active scenario (positions slightly offset so that markers do not overlap).
UPDATE rescue_team SET status = 'ON_SCENE', latitude = 36.8384, longitude = 10.2048 WHERE code = 'FIR-03';
UPDATE rescue_team SET status = 'EN_ROUTE', latitude = 36.8551, longitude = 10.1894 WHERE code = 'AMB-03';
UPDATE rescue_team SET status = 'ON_SCENE', latitude = 36.7693, longitude = 10.2326 WHERE code = 'AMB-05';
UPDATE rescue_team SET status = 'ON_SCENE', latitude = 36.7687, longitude = 10.2335 WHERE code = 'POL-03';
UPDATE rescue_team SET status = 'EN_ROUTE', latitude = 36.8647, longitude = 10.1956 WHERE code = 'SAR-02';
UPDATE rescue_team SET status = 'OUT_OF_SERVICE' WHERE code = 'POL-02';

-- Audit trail derived from the scenario.
INSERT INTO incident_history (incident_id, occurred_at, action, from_status, to_status, actor, details)
SELECT id, reported_at, 'REPORTED', NULL, 'REPORTED', reported_by, 'Emergency reported: ' || title FROM incident;

INSERT INTO incident_history (incident_id, occurred_at, action, from_status, to_status, actor, details)
SELECT a.incident_id, min(a.assigned_at), 'STATUS_CHANGED', 'REPORTED', 'DISPATCHED', 'system', 'First team dispatched'
FROM assignment a GROUP BY a.incident_id;

INSERT INTO incident_history (incident_id, occurred_at, action, from_status, to_status, actor, details)
SELECT a.incident_id, a.assigned_at, 'TEAM_DISPATCHED', NULL, NULL, a.assigned_by,
       t.code || ' dispatched (engine score ' || round(a.engine_score::numeric, 1) || '/100)'
FROM assignment a JOIN rescue_team t ON t.id = a.team_id;

INSERT INTO incident_history (incident_id, occurred_at, action, from_status, to_status, actor, details)
SELECT a.incident_id, min(a.arrived_at), 'STATUS_CHANGED', 'DISPATCHED', 'ON_SCENE', 'system', 'First team on scene'
FROM assignment a WHERE a.arrived_at IS NOT NULL GROUP BY a.incident_id;

INSERT INTO incident_history (incident_id, occurred_at, action, from_status, to_status, actor, details)
SELECT a.incident_id, a.arrived_at, 'TEAM_ON_SCENE', NULL, NULL, t.code, t.code || ' arrived on scene'
FROM assignment a JOIN rescue_team t ON t.id = a.team_id WHERE a.arrived_at IS NOT NULL;

INSERT INTO incident_history (incident_id, occurred_at, action, from_status, to_status, actor, details)
SELECT id, resolved_at, 'STATUS_CHANGED', 'ON_SCENE', 'RESOLVED', reported_by, 'Situation under control, teams released'
FROM incident WHERE status IN ('RESOLVED', 'CLOSED');

INSERT INTO incident_history (incident_id, occurred_at, action, from_status, to_status, actor, details)
SELECT id, updated_at, 'STATUS_CHANGED', 'RESOLVED', 'CLOSED', reported_by, 'Intervention report filed'
FROM incident WHERE status = 'CLOSED';

INSERT INTO incident_history (incident_id, occurred_at, action, from_status, to_status, actor, details)
SELECT id, resolved_at, 'STATUS_CHANGED', 'REPORTED', 'CANCELLED', reported_by, 'False alarm confirmed by the caller'
FROM incident WHERE status = 'CANCELLED';

INSERT INTO system_event (occurred_at, level, source, event_type, message, center_code, ref_code)
SELECT now() - v.ago, v.level, v.source, v.type, v.message, v.center, v.ref
FROM (VALUES
    (interval '38 minutes', 'CRITICAL', 'OPERATOR', 'INCIDENT_REPORTED',
     'CRITICAL fire reported at Charguia 1 industrial zone', 'ARI', 'INC-' || to_char(now(), 'YYYY') || '-0101'),
    (interval '22 minutes', 'WARNING', 'OPERATOR', 'INCIDENT_REPORTED',
     'HIGH road accident reported on the A1 motorway', 'BEN', 'INC-' || to_char(now(), 'YYYY') || '-0102'),
    (interval '9 minutes', 'WARNING', 'OPERATOR', 'INCIDENT_REPORTED',
     'HIGH hazardous-materials incident reported at La Goulette port', 'TUN', 'INC-' || to_char(now(), 'YYYY') || '-0104'),
    (interval '4 minutes', 'WARNING', 'OPERATOR', 'INCIDENT_REPORTED',
     'HIGH medical emergency reported in the Medina', 'TUN', 'INC-' || to_char(now(), 'YYYY') || '-0105')
) AS v (ago, level, source, type, message, center, ref);
