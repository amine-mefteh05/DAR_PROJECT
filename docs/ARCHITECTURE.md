# RESQNET architecture

This document explains how RESQNET is organised, why each distributed technology was chosen for its role,
and how consistency and failures are handled. Diagrams use Mermaid (rendered by GitHub).

## 1. Components and protocols

```mermaid
flowchart LR
    subgraph Host["Operator workstations (host)"]
        C1["JavaFX console<br/>Tunis center"]
        C2["JavaFX console<br/>Ariana center"]
    end

    subgraph Docker["Docker Compose"]
        S["Coordination server<br/>(Java 21)"]
        E["Decision engine<br/>(Python 3.12 + omniORBpy)"]
        B[("ActiveMQ Artemis<br/>JMS broker")]
        D[("PostgreSQL 17")]
        F["Field-unit simulator<br/>(16 simulated vehicles)"]
    end

    C1 -- "RMI (JNDI lookup)<br/>commands and queries" --> S
    C2 -- "RMI" --> S
    S -- "CORBA / IIOP<br/>corbaloc" --> E
    S -- "JDBC<br/>HikariCP + Flyway" --> D
    S -- "JMS topics<br/>live events" --> B
    B -- "JMS (JNDI lookup)<br/>non-durable subscriptions" --> C1
    B -- "JMS" --> C2
    S -- "JMS queue<br/>dispatch orders (selector teamCode)" --> B
    B -- "JMS queue" --> F
    F -- "JMS queue<br/>field reports (transacted)" --> B
    B -- "JMS" --> S
    F -- "UDP heartbeats<br/>HMAC-SHA256" --> S
    F -- "RMI (JNDI)<br/>fleet roster" --> S
```

| Technology | Responsibility in RESQNET | Why this technology |
|---|---|---|
| **CORBA** (JacORB 3.9 ↔ omniORBpy 4.3.5) | Java server calls the **Python decision engine**: explainable ranking of rescue teams for an incident (`recommendTeams`) and triage of active incidents (`prioritizeIncidents`). | Language-neutral, strongly typed contract (IDL) between Java and Python; structured data (structs, enums, sequences, user exceptions) travels over standard IIOP. |
| **RMI** | Every **command and query** of the consoles and of the field gateway: authentication, incidents, teams, allocation, coordination, monitoring (6 remote services). | Synchronous request/response with typed Java objects and checked business exceptions, ideal for operator actions that need an immediate, validated answer. |
| **JMS** (ActiveMQ Artemis) | **Asynchronous fan-out** of live events to every console (topics), **dispatch orders** to field units and **field reports** back to the server (queues). | Decouples producers from consumers; consoles receive changes made by other centers without polling; orders survive a unit being briefly offline. |
| **UDP** | **Heartbeats** of field units every 2 s: position, status, battery. The server detects silent units (link lost) after 8 s. | Lightweight, high-frequency telemetry where losing a datagram is harmless; never used for critical state changes. |
| **JNDI** | **Service discovery**: RMI services bound/looked up through the RMI-registry JNDI provider; JMS connection factory and destinations looked up through the Artemis JNDI provider (`jndi.properties`). | Code uses logical names only (`resqnet.IncidentService`, `topic/incidents`); hosts and physical addresses are deployment configuration. |
| **PostgreSQL** | System of record: incidents, teams, assignments, history, mutual aid, journal. | Transactions, row locks and constraints protect consistency under concurrency. |
| **Docker Compose** | Reproducible environment: database, broker, engine, server, simulator. | One command to start the whole backend; health checks perform real protocol calls. |

## 2. Code organisation

```
resqnet-common      contracts shared by every Java component
  model/            domain vocabulary (enums aligned with the IDL, GeoPoint)
  dto/              immutable, validated records (RMI payloads and JMS bodies)
  rmi/              the six remote interfaces + logical service names
  messaging/        LiveEvent envelope, dispatch orders, field reports, JSON codec, selectors
  telemetry/        UDP heartbeat record + HMAC codec
  jndi/             JNDI helpers and logical JMS names
  config/           layered configuration (system property > env var > file > default)

resqnet-server      coordination server
  persistence/      Database (HikariCP, Flyway, transactions, SQL error translation), repositories
  application/      use cases (IncidentManager, AllocationManager, TeamManager, CoordinationManager,
                    MonitoringManager, AuthManager), MissionCoordinator (state machine), TriageService,
                    SessionRegistry, Journal, Outbox, ports (EventPublisher, DecisionAdvisor, LinkMonitor)
  distributed/rmi   RmiServer (registry, export with deserialization filter, JNDI binding), RemoteServices
  distributed/jms   JmsGateway (JNDI lookups, publisher thread, transacted field-report consumer)
  distributed/udp   HeartbeatReceiver, AgentLinkRegistry (sequence, replay, timeout supervision)
  distributed/corba DecisionEngineClient (JacORB), IdlMapping
  monitoring/       HealthMonitor (probes), Metrics (counters)

resqnet-field-sim   SIMULATION of the rescue fleet (UDP heartbeats, JMS orders/reports, RMI roster)
resqnet-console     JavaFX operator console (service layer, pages, Leaflet map)
decision-engine     Python CORBA server (pure scoring / triage modules + servant + server)
idl/resqnet.idl     single CORBA contract for Java and Python
```

The application layer does not depend on RMI, JMS, UDP or CORBA types: those are adapters around it
(`EventPublisher`, `DecisionAdvisor`, `TelemetryListener`, `LinkMonitor` ports). Tests replace them by
in-memory fakes where the protocol itself is not under test.

## 3. Main flow: from emergency call to arrival on scene

```mermaid
sequenceDiagram
    autonumber
    actor Op as Operator (console)
    participant S as Coordination server
    participant DB as PostgreSQL
    participant E as Decision engine (Python)
    participant B as Artemis
    participant U as Field unit (simulator)

    Op->>S: RMI IncidentService.report(token, request)
    S->>DB: INSERT incident + history (transaction)
    S-->>B: JMS INCIDENT_CREATED (after commit)
    B-->>Op: live event to every console
    Op->>S: RMI AllocationService.recommend(incident)
    S->>DB: load incident + reachable teams
    S->>E: CORBA recommendTeams(IncidentInfo, TeamInfo[]) over IIOP
    E-->>S: AllocationAdvice (ranked, explained)
    S-->>Op: recommendations (score breakdown, ETA)
    Op->>S: RMI AllocationService.dispatch(incident, team)
    S->>DB: lock incident, lock team, validate, INSERT assignment
    S-->>B: JMS ASSIGNMENT_CREATED / TEAM_UPDATED (topics)
    S-->>B: JMS DispatchOrder (queue, selector teamCode = 'FIR-02', TTL 15 min)
    B-->>U: order delivered to its addressee only
    U-->>B: FieldReport ORDER_ACKNOWLEDGED (queue)
    loop every 2 s
        U-)S: UDP heartbeat (position, EN_ROUTE)
        S-->>B: JMS TEAM_TELEMETRY (non-persistent)
        B-->>Op: unit moves on the map
    end
    U-->>B: FieldReport ARRIVED_ON_SCENE (queue)
    B-->>S: consumed in a transacted session
    S->>DB: assignment ON_SCENE, incident ON_SCENE
    S-->>B: JMS updates → every console
```

## 4. Failure detection flow (radio link lost)

```mermaid
sequenceDiagram
    participant U as Field unit
    participant R as HeartbeatReceiver (UDP)
    participant L as AgentLinkRegistry
    participant T as TeamManager
    participant B as Artemis
    participant Op as Consoles

    U-)R: heartbeat seq=41
    R->>L: accept (HMAC ok, seq increasing, clock skew ok)
    Note over U: radio failure: datagrams stop
    loop every second
        L->>L: supervise(): now - lastSeen > 8 s ?
    end
    L->>T: onLinkLost(AMB-02, silence 8 s)
    T->>T: persist link LOST + journal (CRITICAL if on a mission)
    T-->>B: TEAM_UPDATED + ALERT
    B-->>Op: toast "Radio link lost", unit blinks red on the map
    U-)R: heartbeat seq=46 (link restored)
    R->>L: accept: 4 datagrams missed (gap 42..45)
    L->>T: onLinkUp(AMB-02, previous LOST)
```

## 5. Data model

```mermaid
erDiagram
    COORDINATION_CENTER ||--o{ OPERATOR_ACCOUNT : employs
    COORDINATION_CENTER ||--o{ RESCUE_TEAM : owns
    COORDINATION_CENTER ||--o{ INCIDENT : handles
    INCIDENT ||--o{ ASSIGNMENT : "engages"
    RESCUE_TEAM ||--o{ ASSIGNMENT : "is assigned"
    INCIDENT ||--o{ INCIDENT_HISTORY : "audit trail"
    INCIDENT ||--o{ MUTUAL_AID_REQUEST : concerns
    RESCUE_TEAM ||--o{ MUTUAL_AID_REQUEST : "is requested"
    ASSIGNMENT |o--o| MUTUAL_AID_REQUEST : "results from"
```

Constraints enforced by PostgreSQL (`V1__schema.sql`): value domains (`CHECK`), coordinates ranges,
foreign keys, `ux_assignment_active_team` (partial unique index: **a team has at most one active
mission**), `ux_mutual_aid_pending` (one pending request per incident and team), closed assignments must
have `closed_at`, and resolved incidents must have a terminal status.

## 6. Consistency and concurrency

| Concern | Mechanism |
|---|---|
| Two operators dispatch the same team at the same time | Dispatch runs in a transaction that locks the incident row then the team row (`SELECT ... FOR UPDATE`); the partial unique index is the last line of defence. Verified by `ConcurrentDispatchIT` (12 simultaneous dispatches, exactly 1 succeeds). |
| Deadlocks between use cases | One global lock order everywhere: incident → mutual-aid request → team. |
| Events about rolled-back work | Events and dispatch orders are collected in an `Outbox` and published only after the commit. |
| Out-of-order or duplicated events | Every incident/team event carries a full snapshot with a version; consoles keep the newest version. Field reports are idempotent (late or duplicate reports are ignored). |
| Console started while events are published | Subscribe-then-snapshot: a second RMI snapshot is taken once the JMS subscription is live; snapshots are merged by version, never copied blindly over newer event data. |
| Processing failure of a field report | Field reports are consumed in a transacted JMS session: an exception rolls back and the broker redelivers (verified by `JmsGatewayIT`). |
| Concurrent RMI calls | RMI dispatches calls on several threads; managers are stateless, shared state is in thread-safe structures and in the database. |
| UDP loss, duplicates, replay, restarts | Per-unit `(bootId, sequence)` ordering, HMAC authentication, clock-skew window; gaps are counted as lost datagrams. |

## 7. Failure handling

| Failure | Behaviour |
|---|---|
| Decision engine down | `TRANSIENT` raised by JacORB in about 0.1 s (no retries) → `ServiceUnavailableException`; the console shows "Recommendations unavailable" (allocation page and top bar) and offers manual dispatch; triage keeps the last ranking; health monitor marks the engine DOWN and journals it. |
| Broker down | The server's single publisher thread keeps events in a bounded queue (20 000), retries the connection every 3 s and re-queues a message whose send failed; health shows DOWN; consoles keep working through RMI and resynchronise every 30 s. |
| Database down | Remote calls fail after the pool timeout (5 s) with `ServiceUnavailableException` ("The database is unavailable, please retry in a moment"); the probe reports DOWN and the change is broadcast over JMS at once (it cannot be journaled while the database is down); the pool reconnects by itself once PostgreSQL is back. Observed by stopping the container for 25 s: DOWN detected after about 7 s, first sign-in after the restart successful (72 ms), data intact (named volume `pgdata`). |
| Field unit silent | Declared LOST after 8 s, alert to every center (CRITICAL when on a mission); the unit cannot be dispatched until its link is back. |
| Server unreachable from a console | Calls fail with a clear message, the top bar shows "Server unreachable" in red, the sign-in screen offers a retry. |

## 8. Security measures

- Operator authentication with salted PBKDF2-HMAC-SHA256 (120 000 iterations), constant-time comparison,
  timing-safe handling of unknown users, lockout after 5 failures, random 256-bit session tokens.
- Role checks (dispatcher, supervisor, field gateway) and center ownership checks on every mutation.
- RMI: per-object **deserialization allow-list** (`ObjectInputFilter`): only RESQNET contract classes and a
  few JDK value types can be deserialized from remote arguments.
- UDP: HMAC-SHA256 on every datagram, size limit, replay and staleness rejection.
- JMS: authenticated broker connections, injection-safe message selectors, JSON payloads (no Java
  serialization over JMS).
- Input validation on the server for every remote input (operational area, lengths, ranges), plus database
  constraints. Internal errors are never exposed to clients (opaque reference id).
- Configuration and credentials outside the code (environment variables); development defaults only.
