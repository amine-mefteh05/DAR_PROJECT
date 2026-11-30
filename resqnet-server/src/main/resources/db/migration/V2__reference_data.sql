-- Reference data: coordination centers of Greater Tunis, operator accounts and the rescue fleet.
-- Demo passwords (development only): operators "resqnet2026", field gateway "field-gateway-dev".

INSERT INTO coordination_center (code, name, region, latitude, longitude, phone) VALUES
    ('TUN', 'Tunis Central Coordination Center', 'Tunis', 36.8065, 10.1815, '+216 71 000 190'),
    ('ARI', 'Ariana North Coordination Center', 'Ariana', 36.8625, 10.1956, '+216 70 000 198'),
    ('BEN', 'Ben Arous South Coordination Center', 'Ben Arous', 36.7531, 10.2189, '+216 79 000 197');

INSERT INTO operator_account (username, display_name, role, center_id, password_hash)
SELECT v.username, v.display_name, v.role, c.id, v.password_hash
FROM (VALUES
    ('tunis.dispatch', 'Sarra Ben Salah', 'DISPATCHER', 'TUN',
     'pbkdf2-sha256$120000$teHqN46fUZcNzncymz0nag$FJI5JlOebkHgPE4mHOlotrHb68B1NjpJlX285dZ3Fos'),
    ('tunis.supervisor', 'Youssef Trabelsi', 'SUPERVISOR', 'TUN',
     'pbkdf2-sha256$120000$GLot7F20zvoUTiSXBFmQ2Q$RQR3HshaPwHEDxtkVoG436zRBjk1mqp5rNDsaEhROFw'),
    ('ariana.dispatch', 'Ines Gharbi', 'DISPATCHER', 'ARI',
     'pbkdf2-sha256$120000$wLzS3nw/5V4qH0HgFoLVoQ$UMocP9psx8eIjWrBlfae36JzadfwgyA0h1Y04Cx0nzc'),
    ('benarous.dispatch', 'Karim Jaziri', 'DISPATCHER', 'BEN',
     'pbkdf2-sha256$120000$ZLXsslvt15x0LZgTMtfsgA$ywIx/A1XDxoB28QC23RKLEZoS15NJW0W1K+a6ztijwI'),
    ('field-gateway', 'Field unit gateway', 'FIELD_GATEWAY', 'TUN',
     'pbkdf2-sha256$120000$D8ioM1tvuXsQqIAzBNRLfA$J1ToX9PJSX2GcnBL88YmHcclWTcqcqsI1v/2ngH7Ryk')
) AS v (username, display_name, role, center_code, password_hash)
JOIN coordination_center c ON c.code = v.center_code;

INSERT INTO rescue_team (code, name, type, center_id, crew_size, base_latitude, base_longitude, latitude, longitude)
SELECT v.code, v.name, v.type, c.id, v.crew, v.lat, v.lon, v.lat, v.lon
FROM (VALUES
    ('FIR-01', 'Tunis Fire Brigade 1',        'FIRE_BRIGADE',  'TUN', 5, 36.8016, 10.1741),
    ('FIR-02', 'Tunis Fire Brigade 2',        'FIRE_BRIGADE',  'TUN', 4, 36.8189, 10.1658),
    ('AMB-01', 'SAMU Tunis Ambulance 1',      'AMBULANCE',     'TUN', 2, 36.8027, 10.1625),
    ('AMB-02', 'SAMU Tunis Ambulance 2',      'AMBULANCE',     'TUN', 3, 36.8113, 10.1835),
    ('POL-01', 'Tunis Police Patrol 1',       'POLICE',        'TUN', 2, 36.7994, 10.1903),
    ('SAR-01', 'Tunis Search & Rescue 1',     'SEARCH_RESCUE', 'TUN', 6, 36.8241, 10.1911),
    ('HAZ-01', 'La Goulette Hazmat Unit',     'HAZMAT_UNIT',   'TUN', 4, 36.8183, 10.3050),
    ('FIR-03', 'Ariana Fire Brigade 1',       'FIRE_BRIGADE',  'ARI', 5, 36.8601, 10.1934),
    ('AMB-03', 'Ariana Ambulance 1',          'AMBULANCE',     'ARI', 2, 36.8665, 10.1789),
    ('AMB-04', 'Ariana Ambulance 2',          'AMBULANCE',     'ARI', 2, 36.8478, 10.2101),
    ('POL-02', 'Ariana Police Patrol 1',      'POLICE',        'ARI', 2, 36.8552, 10.1650),
    ('SAR-02', 'Ariana Search & Rescue 1',    'SEARCH_RESCUE', 'ARI', 5, 36.8720, 10.2050),
    ('FIR-04', 'Ben Arous Fire Brigade 1',    'FIRE_BRIGADE',  'BEN', 5, 36.7545, 10.2275),
    ('AMB-05', 'Ben Arous Ambulance 1',       'AMBULANCE',     'BEN', 2, 36.7482, 10.2140),
    ('POL-03', 'Ben Arous Police Patrol 1',   'POLICE',        'BEN', 2, 36.7610, 10.2312),
    ('HAZ-02', 'Rades Hazmat Unit',           'HAZMAT_UNIT',   'BEN', 4, 36.7681, 10.2758)
) AS v (code, name, type, center_code, crew, lat, lon)
JOIN coordination_center c ON c.code = v.center_code;
