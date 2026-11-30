-- RESQNET schema. Business rules enforced by the database are the last line of defence:
-- even a buggy or concurrent client cannot create inconsistent data.

CREATE TABLE coordination_center (
    id          SMALLSERIAL PRIMARY KEY,
    code        VARCHAR(12)  NOT NULL UNIQUE CHECK (code ~ '^[A-Z]{2,12}$'),
    name        VARCHAR(120) NOT NULL,
    region      VARCHAR(120) NOT NULL,
    latitude    DOUBLE PRECISION NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude   DOUBLE PRECISION NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    phone       VARCHAR(32),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE operator_account (
    id            SERIAL PRIMARY KEY,
    username      VARCHAR(40)  NOT NULL UNIQUE CHECK (username ~ '^[a-z0-9._-]{3,40}$'),
    display_name  VARCHAR(80)  NOT NULL,
    role          VARCHAR(16)  NOT NULL CHECK (role IN ('DISPATCHER', 'SUPERVISOR', 'FIELD_GATEWAY')),
    center_id     SMALLINT     NOT NULL REFERENCES coordination_center (id),
    password_hash VARCHAR(200) NOT NULL,
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE rescue_team (
    id                SERIAL PRIMARY KEY,
    code              VARCHAR(16) NOT NULL UNIQUE CHECK (code ~ '^[A-Z]{2,5}-[0-9]{2,3}$'),
    name              VARCHAR(80) NOT NULL,
    type              VARCHAR(20) NOT NULL
                      CHECK (type IN ('FIRE_BRIGADE', 'AMBULANCE', 'POLICE', 'SEARCH_RESCUE', 'HAZMAT_UNIT')),
    center_id         SMALLINT    NOT NULL REFERENCES coordination_center (id),
    status            VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE'
                      CHECK (status IN ('AVAILABLE', 'EN_ROUTE', 'ON_SCENE', 'RETURNING', 'OUT_OF_SERVICE')),
    crew_size         SMALLINT    NOT NULL CHECK (crew_size BETWEEN 1 AND 20),
    base_latitude     DOUBLE PRECISION NOT NULL CHECK (base_latitude BETWEEN -90 AND 90),
    base_longitude    DOUBLE PRECISION NOT NULL CHECK (base_longitude BETWEEN -180 AND 180),
    latitude          DOUBLE PRECISION NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude         DOUBLE PRECISION NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    link_status       VARCHAR(10) NOT NULL DEFAULT 'UNKNOWN' CHECK (link_status IN ('UNKNOWN', 'ONLINE', 'LOST')),
    last_heartbeat_at TIMESTAMPTZ,
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    version           BIGINT      NOT NULL DEFAULT 0
);
CREATE INDEX ix_team_center ON rescue_team (center_id);

CREATE SEQUENCE incident_number_seq;

CREATE TABLE incident (
    id                 BIGSERIAL PRIMARY KEY,
    code               VARCHAR(20)  NOT NULL UNIQUE,
    title              VARCHAR(140) NOT NULL CHECK (length(btrim(title)) >= 3),
    category           VARCHAR(24)  NOT NULL
                       CHECK (category IN ('FIRE', 'ROAD_ACCIDENT', 'FLOOD', 'NATURAL_DISASTER',
                                           'MEDICAL_EMERGENCY', 'HAZMAT', 'OTHER')),
    severity           SMALLINT     NOT NULL CHECK (severity BETWEEN 1 AND 4),
    status             VARCHAR(16)  NOT NULL DEFAULT 'REPORTED'
                       CHECK (status IN ('REPORTED', 'DISPATCHED', 'ON_SCENE', 'RESOLVED', 'CLOSED', 'CANCELLED')),
    description        VARCHAR(2000),
    address            VARCHAR(200),
    latitude           DOUBLE PRECISION NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude          DOUBLE PRECISION NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    estimated_victims  INTEGER      NOT NULL DEFAULT 0 CHECK (estimated_victims BETWEEN 0 AND 10000),
    center_id          SMALLINT     NOT NULL REFERENCES coordination_center (id),
    reported_by        VARCHAR(40)  NOT NULL,
    reported_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    resolved_at        TIMESTAMPTZ,
    priority_score     DOUBLE PRECISION CHECK (priority_score BETWEEN 0 AND 100),
    priority_rank      SMALLINT,
    priority_rationale VARCHAR(300),
    priority_at        TIMESTAMPTZ,
    version            BIGINT       NOT NULL DEFAULT 0,
    CHECK (resolved_at IS NULL OR status IN ('RESOLVED', 'CLOSED', 'CANCELLED'))
);
CREATE INDEX ix_incident_status ON incident (status);
CREATE INDEX ix_incident_center ON incident (center_id);
CREATE INDEX ix_incident_reported ON incident (reported_at DESC);

CREATE TABLE assignment (
    id                  BIGSERIAL PRIMARY KEY,
    incident_id         BIGINT      NOT NULL REFERENCES incident (id),
    team_id             INTEGER     NOT NULL REFERENCES rescue_team (id),
    status              VARCHAR(12) NOT NULL DEFAULT 'DISPATCHED'
                        CHECK (status IN ('DISPATCHED', 'ON_SCENE', 'COMPLETED', 'CANCELLED')),
    assigned_by         VARCHAR(40) NOT NULL,
    assigning_center_id SMALLINT    NOT NULL REFERENCES coordination_center (id),
    mutual_aid          BOOLEAN     NOT NULL DEFAULT FALSE,
    engine_score        DOUBLE PRECISION,
    engine_rationale    VARCHAR(500),
    distance_km         DOUBLE PRECISION CHECK (distance_km >= 0),
    eta_minutes         DOUBLE PRECISION CHECK (eta_minutes >= 0),
    assigned_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    arrived_at          TIMESTAMPTZ,
    closed_at           TIMESTAMPTZ,
    CHECK ((status IN ('COMPLETED', 'CANCELLED')) = (closed_at IS NOT NULL))
);
-- A team can be engaged on at most one active mission: protects against conflicting assignments,
-- whatever the number of concurrent dispatch requests.
CREATE UNIQUE INDEX ux_assignment_active_team ON assignment (team_id) WHERE status IN ('DISPATCHED', 'ON_SCENE');
CREATE INDEX ix_assignment_incident ON assignment (incident_id);
CREATE INDEX ix_assignment_assigned_at ON assignment (assigned_at);

CREATE TABLE incident_history (
    id           BIGSERIAL PRIMARY KEY,
    incident_id  BIGINT      NOT NULL REFERENCES incident (id) ON DELETE CASCADE,
    occurred_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    action       VARCHAR(32) NOT NULL,
    from_status  VARCHAR(16),
    to_status    VARCHAR(16),
    actor        VARCHAR(60) NOT NULL,
    details      VARCHAR(500)
);
CREATE INDEX ix_history_incident ON incident_history (incident_id, occurred_at);

CREATE TABLE mutual_aid_request (
    id                   BIGSERIAL PRIMARY KEY,
    incident_id          BIGINT      NOT NULL REFERENCES incident (id),
    team_id              INTEGER     NOT NULL REFERENCES rescue_team (id),
    requesting_center_id SMALLINT    NOT NULL REFERENCES coordination_center (id),
    target_center_id     SMALLINT    NOT NULL REFERENCES coordination_center (id),
    status               VARCHAR(10) NOT NULL DEFAULT 'PENDING'
                         CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELLED')),
    requested_by         VARCHAR(40) NOT NULL,
    message              VARCHAR(300),
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    responded_by         VARCHAR(40),
    responded_at         TIMESTAMPTZ,
    response_note        VARCHAR(300),
    assignment_id        BIGINT REFERENCES assignment (id),
    CHECK (requesting_center_id <> target_center_id)
);
CREATE UNIQUE INDEX ux_mutual_aid_pending ON mutual_aid_request (incident_id, team_id) WHERE status = 'PENDING';

CREATE TABLE system_event (
    id           BIGSERIAL PRIMARY KEY,
    occurred_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    level        VARCHAR(10) NOT NULL CHECK (level IN ('INFO', 'WARNING', 'CRITICAL')),
    source       VARCHAR(16) NOT NULL,
    event_type   VARCHAR(40) NOT NULL,
    message      VARCHAR(500) NOT NULL,
    center_code  VARCHAR(12),
    ref_code     VARCHAR(20)
);
CREATE INDEX ix_system_event_time ON system_event (occurred_at DESC);
