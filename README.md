# RESQNET: Distributed Emergency Coordination Platform

RESQNET connects the **emergency coordination centers** of Greater Tunis with their **rescue teams in the
field**. Operators report emergencies, a **Python decision engine** recommends the best teams through
**CORBA**, the **Java** coordination server validates and dispatches them, every console sees the
operational picture change **live**, and silent field units are detected within seconds.

![Java 21](https://img.shields.io/badge/Java-21_LTS-orange)
![JavaFX 21](https://img.shields.io/badge/JavaFX-21_LTS-blue)
![CORBA](https://img.shields.io/badge/CORBA-JacORB_%E2%86%94_omniORBpy-purple)
![RMI](https://img.shields.io/badge/RMI-6_services-informational)
![JMS](https://img.shields.io/badge/JMS-ActiveMQ_Artemis_2.57-red)
![UDP](https://img.shields.io/badge/UDP-HMAC_heartbeats-green)
![JNDI](https://img.shields.io/badge/JNDI-service_discovery-lightgrey)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-17-336791)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED)

![RESQNET operator console: overview](docs/screenshots/overview.png)

---

## Contents

1. [The concept](#1-the-concept)
2. [Distributed technologies and their roles](#2-distributed-technologies-and-their-roles)
3. [Architecture](#3-architecture)
4. [Features](#4-features)
5. [Getting started](#5-getting-started)
6. [Demonstration](#6-demonstration)
7. [CORBA interoperability](#7-corba-interoperability)
8. [Tests](#8-tests)
9. [Project structure](#9-project-structure)
10. [Configuration](#10-configuration)
11. [Security and reliability](#11-security-and-reliability)
12. [Team and collaboration](#12-team-and-collaboration)
13. [Implementation status](#13-implementation-status)
14. [Credits](#14-credits)

---

## 1. The concept

During a major incident (fire, road accident, flood, natural disaster), several independent actors
must act together: regional coordination centers, fire brigades, ambulances, police, search & rescue
and hazmat units. RESQNET is the operational layer that connects them:

- an **operator console** per coordination center (JavaFX), with a live map of incidents and units;
- a **coordination server** that is the single source of truth (PostgreSQL) and enforces the rules
  (a team cannot be engaged twice, only reachable teams can be dispatched, centers own their incidents);
- an independent **decision engine** written in Python that ranks the candidate teams with an
  explainable score and triages active incidents;
- **field units** that report their position over UDP and receive their orders through a message queue
  (simulated in this project, clearly identified as such).

The demo scenario covers three centers (Tunis, Ariana, Ben Arous), 16 rescue teams and a realistic
set of incidents whose timestamps are relative to the moment the database is created.

## 2. Distributed technologies and their roles

Each technology has one clear responsibility. See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the
reasoning behind each choice.

| Technology | What it does in RESQNET | Where |
|---|---|---|
| **CORBA** (Java JacORB 3.9 ↔ Python omniORBpy 4.3.5, IIOP) | The Java server calls the **Python decision engine**: `recommendTeams` (explainable ranking) and `prioritizeIncidents` (triage). Structs, enums, sequences and a user exception defined in [`idl/resqnet.idl`](idl/resqnet.idl). | `decision-engine/`, `resqnet-server/.../distributed/corba` |
| **RMI** | Six remote services for every command and query: `AuthService`, `IncidentService`, `TeamService`, `AllocationService`, `CoordinationService`, `MonitoringService`. Typed DTOs, checked business exceptions, deserialization allow-list, concurrent calls. | `resqnet-common/.../rmi`, `resqnet-server/.../distributed/rmi` |
| **JMS** (ActiveMQ Artemis) | **Topics**: live events to every console (incidents, teams, assignments, alerts, coordination, system). **Queues**: dispatch orders to each unit (selector on `teamCode`, TTL) and reliable field reports back (transacted consumer with redelivery). | `resqnet-server/.../distributed/jms`, `resqnet-console/.../service/LiveFeed.java`, `resqnet-field-sim` |
| **UDP** | Heartbeats every 2 s from every field unit (position, status, battery), authenticated with HMAC-SHA256; the server declares a unit LOST after 8 s of silence and counts lost datagrams from sequence gaps. | `resqnet-server/.../distributed/udp`, `resqnet-field-sim` |
| **JNDI** | Discovery of the RMI services (RMI-registry provider: `rmi://host:1099`, names `resqnet.*`) and of the JMS connection factory and destinations (Artemis provider, `jndi.properties`). Code uses logical names only. | `resqnet-common/.../jndi` |
| **PostgreSQL + Flyway** | Persistence of incidents, teams, assignments, history, mutual aid and journal, with constraints protecting consistency. | `resqnet-server/src/main/resources/db` |
| **Docker Compose** | PostgreSQL, Artemis, decision engine, coordination server and fleet simulator, with health checks that perform real protocol calls. | `docker-compose.yml`, `deploy/` |

## 3. Architecture

```mermaid
flowchart LR
    C["JavaFX consoles<br/>(one per center)"] -- "RMI via JNDI" --> S["Coordination server<br/>Java 21"]
    S -- "CORBA / IIOP" --> E["Decision engine<br/>Python + omniORBpy"]
    S -- JDBC --> D[("PostgreSQL")]
    S -- "JMS topics" --> B[("Artemis")]
    B -- "live events" --> C
    S -- "JMS queue: orders" --> B
    B -- orders --> F["Field units<br/>(simulated)"]
    F -- "JMS queue: reports" --> B
    F -- "UDP heartbeats" --> S
```

- **Commands and queries** are synchronous RMI calls; **notifications** are asynchronous JMS messages
  (no RMI callbacks, so consoles behind firewalls or NAT keep working).
- The **decision engine only advises**. Every dispatch is validated by the Java server inside a
  transaction (row locks with a global lock order, plus a partial unique index).
- Events are published **after commit** (outbox), carry a **version**, and consoles merge them with RMI
  snapshots without ever rolling back newer data (*subscribe-then-snapshot*).

Detailed diagrams (components, dispatch sequence, failure detection, data model, consistency,
failure handling): **[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)**.

## 4. Features

| Screen | What the operator can do |
|---|---|
| **Overview** | See the situation at a glance: open and critical incidents, incidents awaiting dispatch (longest wait), team availability, unreachable units, average response time; incidents requiring attention in priority order with one action each; situation map; available, committed and unavailable teams by type; recent operational activity. |
| **Map** | Light map of Greater Tunis: incidents by severity (dashed ring while awaiting dispatch, priority rank), teams by state moving in real time, coordination centers, dispatch routes; details and actions for the selected item; offline grid when tiles cannot be loaded. |
| **Incidents** | Open, awaiting dispatch, in progress and closed views with live counts; search, severity, category and center filters; details with location, casualties, caller report, assigned teams (recall), timeline, status updates and notes. |
| **Rescue teams** | Teams grouped as *needs attention*, *available*, *committed* and *unavailable*, with assignment, radio contact and battery from field telemetry; supervisors register teams and take them in or out of service. |
| **Resource allocation** | Ranked recommendations with arrival time, match score and a plain-language reason, a "why this team" breakdown, confirmed dispatch, mutual-aid requests to other centers, and manual dispatch if the decision engine is unavailable. |
| **Coordination centers** | The three centers side by side; mutual-aid requests to accept or decline; history of requests sent and received. |
| **System monitoring** | The technical view, for administrators: service probes with technology and endpoint (JDBC, JMS, CORBA/IIOP, RMI, UDP), traffic counters, UDP telemetry links with the **simulated** radio failure, full event journal. |

Operational screens speak the operators' language; the distributed technologies are visible on
*System monitoring*. The top bar summarises the platform's health in operational terms (for example
"Recommendations unavailable" when the CORBA engine is down).

| | |
|---|---|
| ![Map](docs/screenshots/map.png) | ![Allocation](docs/screenshots/allocation.png) |
| Map, with an incident selected | Resource allocation |
| ![Incidents](docs/screenshots/incidents.png) | ![Teams](docs/screenshots/teams.png) |
| Incidents | Rescue teams (one unit unreachable) |
| ![Centers](docs/screenshots/centers.png) | ![Monitoring](docs/screenshots/monitoring.png) |
| Coordination centers and mutual aid | System monitoring |

More captures: [sign-in](docs/screenshots/login.png), [incident report](docs/screenshots/report-incident.png),
full-length [overview](docs/screenshots/overview-full.png) and [monitoring](docs/screenshots/monitoring-full.png),
and the minimum window size (1200 × 760): [overview](docs/screenshots/overview-1200x760.png),
[incidents](docs/screenshots/incidents-1200x760.png).

**Design.** The interface follows a documented design system (colour used only for meaning, plain-language
status vocabulary, measured contrast, responsive rules): [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md).
The images supplied for the project are inventoried, with the reasons for using or not using each one, in
[docs/DESIGN_ASSET_INVENTORY.md](docs/DESIGN_ASSET_INVENTORY.md).

## 5. Getting started

### Prerequisites

- **Docker Desktop** (Compose v2+) for the backend.
- **JDK 21** for the JavaFX console (and for building). The scripts find a JDK 21 automatically
  (`JAVA_HOME`, Adoptium, `.jdks`, VS Code Java pack); Maven is provided by the wrapper (`mvnw`).
- Windows, macOS or Linux. Commands below use PowerShell; `.sh` equivalents exist in `scripts/`.

### Quick start (three commands)

```powershell
git clone <repository-url> resqnet; cd resqnet
.\scripts\start-backend.ps1                         # builds and starts the whole backend in Docker
.\scripts\start-console.ps1 -User tunis.dispatch     # opens an operator console (signed in)
```

`start-backend` starts PostgreSQL, Artemis, the Python decision engine, the coordination server and the
fleet simulator, and waits until the server is healthy (first build: a few minutes).
Open more consoles to see the multi-center coordination, e.g. `-User ariana.dispatch`.

### Demo accounts (development only)

| Username | Name | Role | Center |
|---|---|---|---|
| `tunis.dispatch` | Sarra Ben Salah | Dispatcher | TUN |
| `tunis.supervisor` | Youssef Trabelsi | Supervisor (fleet management) | TUN |
| `ariana.dispatch` | Ines Gharbi | Dispatcher | ARI |
| `benarous.dispatch` | Karim Jaziri | Dispatcher | BEN |

Password: `resqnet2026`. Accounts are stored with PBKDF2 hashes; the sign-in screen offers one-click
demo accounts.

### Useful commands

| Purpose | Command |
|---|---|
| Reset the demo scenario (erase data) | `.\scripts\reset-demo.ps1` |
| Check the whole chain end to end (RMI, CORBA, JMS, UDP) | `.\scripts\e2e-check.ps1` |
| Status and logs | `docker compose ps` · `docker logs -f resqnet-server` |
| See CORBA requests arriving in Python | `docker logs -f resqnet-decision-engine` |
| Artemis web console | http://localhost:8161/console (`resqnet` / `resqnet-dev-password`) |
| Development mode (server and simulator from sources) | `.\scripts\dev-run.ps1 server` and `.\scripts\dev-run.ps1 field-sim` |
| Simulator command line (dev mode) | `list`, `cut AMB-02 30`, `restore AMB-02`, `quit` |
| Stop everything | `docker compose down` (add `-v` to erase data) |

Ports: RMI registry 1099, RMI objects 1100, UDP 9876, IIOP 1050, JMS 61616, PostgreSQL 5432.

## 6. Demonstration

The 2–3 minute video script, step by step, with what to show and say:
**[docs/DEMO_SCRIPT.md](docs/DEMO_SCRIPT.md)**.

1. Dashboard and live map with incidents and units. 2. A new critical fire is reported (RMI) and
broadcast to every console (JMS). 3. The Python engine ranks the teams (CORBA) with an explained score.
4. The Java server validates and dispatches; the order reaches the unit through a JMS queue.
5. The unit drives to the incident (UDP telemetry). 6. A simulated radio failure is detected within
8 seconds (UDP supervision) and broadcast as an alert.

## 7. CORBA interoperability

The heart of the "excellence" part: a **Java** client and a **Python** server exchanging structured data
over standard **IIOP**, generated from one IDL file. ORB selection, proof of concept, findings and how to
verify it (automated and manual): **[docs/CORBA_INTEROP.md](docs/CORBA_INTEROP.md)**.

```text
recommendTeams INC-2026-0107 FIRE sev=4 candidates=10 excluded=6 -> FIR-02 (73.1) in 0.30 ms   (Python log)
CORBA recommendTeams(INC-2026-0107) -> 4 recommendation(s), engine 0.30 ms, round trip 3.81 ms (Java log)
```

## 8. Tests

```powershell
.\scripts\run-tests.ps1        # Java unit + integration tests, then Python tests (Docker required)
.\mvnw.cmd test                # Java unit tests only (no Docker)
.\scripts\e2e-check.ps1        # end-to-end check of the running stack: RMI, CORBA, JMS and UDP in 10 steps
```

| Suite | Count | What it proves |
|---|---|---|
| `resqnet-common` unit tests | 17 | HMAC heartbeat codec (tampering, wrong secret, oversize, out-of-range), JSON event envelope, selector injection, domain rules, geo maths, Java serialization of DTOs, version stamped by the build. |
| `resqnet-server` unit tests | 7 | IDL enum alignment (Java ↔ IDL), UDP link supervision with a controllable clock (timeout, recovery, replay, staleness, reboot). |
| `resqnet-server` integration tests | 22 | Real PostgreSQL (Testcontainers): full mission lifecycle, authorization rules, mutual aid, engine outage fallback, **12 concurrent dispatches → exactly one assignment**, DB constraint. **CORBA interop** with the real Python engine image. **JMS** on an embedded Artemis broker (selectors, queues, transacted redelivery, JNDI). **RMI** over TCP with JNDI lookups, typed exceptions, deserialization filter. **UDP** over real sockets (silence detection, forged datagrams). |
| `resqnet-field-sim` unit tests | 2 | Simulated vehicle state machine (dispatch, arrival, recall, return to base; radio cut keeps sequence numbers advancing). |
| `resqnet-console` unit tests | 3 | Consistency of the console's live picture, run on the JavaFX thread without a window: stale JMS events are ignored, an RMI snapshot never rolls back newer events (subscribe-then-snapshot), no duplicate notifications. |
| Python `decision-engine/tests` | 25 | Scoring and triage rules, input validation, and IIOP round trips (omniORBpy client → engine process). |

76 automated tests, all passing on 1 December 2026 for release 1.1.0, plus the end-to-end check (passed in
74 s against the 1.1.0 Docker images) and failure experiments (database outage, container recreation, radio
loss). Detailed inventory, results and outputs: **[docs/TESTING.md](docs/TESTING.md)**.

## 9. Project structure

```
resqnet/
├── idl/resqnet.idl            CORBA contract shared by Java and Python
├── decision-engine/           Python decision engine (omniORBpy), Dockerfile, pytest suite
├── resqnet-common/            shared contracts: DTOs, RMI interfaces, JMS messages, UDP protocol, JNDI
├── resqnet-server/            coordination server (RMI, JMS, UDP, CORBA client, PostgreSQL)
├── resqnet-field-sim/         SIMULATION of the rescue fleet (UDP heartbeats, JMS orders/reports)
├── resqnet-console/           JavaFX operator console (Leaflet map in a WebView)
├── assets/images/             design assets supplied for the console (selection: docs/DESIGN_ASSET_INVENTORY.md)
├── deploy/                    Dockerfile of the Java services
├── docs/                      architecture, CORBA report, design system, demo script, tests, screenshots
├── scripts/                   start, test, end-to-end check and reset scripts (PowerShell and shell)
├── docker-compose.yml
└── pom.xml                    Maven multi-module build (wrapper: mvnw / mvnw.cmd)
```

## 10. Configuration

Every setting has a development default (matching `docker-compose.yml`) and can be overridden by a
system property or an environment variable: `resqnet.db.url` → `RESQNET_DB_URL`,
`resqnet.rmi.hostname` → `RESQNET_RMI_HOSTNAME`, and so on. Copy `.env.example` to `.env` to change the
Docker credentials and secrets.

| Setting | Default | Meaning |
|---|---|---|
| `RESQNET_DB_URL`, `_USER`, `_PASSWORD` | `jdbc:postgresql://localhost:5432/resqnet` | PostgreSQL |
| `RESQNET_DB_DEMO_DATA` | `true` | load the demo scenario (separate Flyway location) |
| `RESQNET_JMS_URL`, `_USER`, `_PASSWORD` | `tcp://localhost:61616?...` | Artemis (JNDI connection factory URL) |
| `RESQNET_RMI_HOSTNAME`, `_REGISTRY_PORT`, `_OBJECT_PORT` | `localhost`, 1099, 1100 | host name written in RMI stubs, fixed ports |
| `RESQNET_UDP_PORT`, `RESQNET_TELEMETRY_SECRET`, `RESQNET_TELEMETRY_TIMEOUT` | 9876, *(dev secret)*, 8 s | heartbeats |
| `RESQNET_ENGINE_HOST`, `_PORT`, `_TIMEOUT` | `localhost`, 1050, 5 s | CORBA decision engine |
| `RESQNET_SIM_SPEED_FACTOR` | 8 | time acceleration of the simulated vehicles |
| `RESQNET_MAP_OFFLINE` | `false` | console: never download map tiles |

## 11. Security and reliability

- PBKDF2 passwords, session tokens, roles (dispatcher, supervisor, field gateway), lockout after failed
  sign-ins, center ownership checks on every mutation.
- RMI deserialization **allow-list** on every exported object; UDP datagrams **authenticated by
  HMAC-SHA256** with replay and staleness protection; JSON (not Java serialization) over JMS.
- Server-side validation of every remote input and database constraints; internal errors are never
  exposed to clients.
- Row locks, global lock order and a partial unique index against conflicting assignments; publication
  after commit; versioned events; transacted consumption of field reports.
- Graceful degradation: engine down → manual dispatch; broker down → RMI keeps working and the server
  buffers events; unit silent → LOST, not dispatchable.

## 12. Team and collaboration

**Branching model**: `main` (releases) ← `develop` (integration) ← `feature/*` (one branch per piece of
work, merged with `--no-ff` so the history shows each feature). Commits follow
[Conventional Commits](https://www.conventionalcommits.org) (`feat(server): ...`, `fix(console): ...`).

**Responsibilities** (binôme; replace the placeholders with your names):

| Area | Owner |
|---|---|
| CORBA contract and Python decision engine, CORBA client, triage | *Student A* |
| Coordination server: RMI services, persistence, concurrency, security | *Student A* |
| JMS messaging, UDP telemetry and fleet simulator | *Student B* |
| JavaFX console: design system, pages, live map | *Student B* |
| Docker environment, tests, documentation, video | shared |

The initial implementation commits carry a `Co-Authored-By` trailer because they were produced with an
AI coding assistant; each team member should continue on feature branches with their own commits.

## 13. Implementation status

| Requirement | Status |
|---|---|
| CORBA interoperability Java ↔ Python (IDL, server in Python, Java client, structured data, failures) | ✅ done, tested (`CorbaInteropIT`, pytest IIOP round trips) |
| RMI services (remote interfaces, registry, lookup, exceptions, multiple clients, thread safety) | ✅ done, tested (`RmiEndToEndIT`, `ConcurrentDispatchIT`) |
| JMS with Artemis (topics, queues, selectors, asynchronous consumers) | ✅ done, tested (`JmsGatewayIT`) |
| UDP heartbeats with timeout-based failure detection | ✅ done, tested (`AgentLinkRegistryTest`, `HeartbeatReceiverIT`) |
| JNDI for JMS resources and RMI service discovery | ✅ done, used by every component and in tests |
| PostgreSQL persistence with Flyway, constraints, restart persistence | ✅ done (named volume; verified by recreating the database container) |
| Overview, map, incidents, teams, allocation, centers, monitoring | ✅ done |
| Professional interface: design system, light theme, plain-language status, responsive from 1200 × 760 | ✅ done ([docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md)), checked at 1200 × 760, 1440 × 900 and 1920 × 1080 |
| Docker Compose with health checks | ✅ done |
| Demo scenario and video script | ✅ done ([docs/DEMO_SCRIPT.md](docs/DEMO_SCRIPT.md)) |
| TLS for RMI / JMS / PostgreSQL | ⏳ not implemented (optional improvement: `SslRMIServerSocketFactory`, Artemis SSL acceptor) |
| Native installer for the console (jpackage) | ⏳ not implemented (the console runs from the jar or the scripts) |

## 14. Credits

- Map tiles: Esri World Light Gray Canvas (Esri, HERE, Garmin, © OpenStreetMap contributors); map
  library: [Leaflet](https://leafletjs.com) 1.9.4 (BSD-2-Clause), bundled.
- Sign-in photograph: `assets/images/emergency_operations.png`, supplied by the project team for this
  private repository (see [docs/DESIGN_ASSET_INVENTORY.md](docs/DESIGN_ASSET_INVENTORY.md)).
- Fonts: [Inter](https://rsms.me/inter/) and [JetBrains Mono](https://www.jetbrains.com/lp/mono/)
  (SIL Open Font License), bundled.
- UI: [AtlantaFX](https://github.com/mkpaz/atlantafx) (MIT), [Ikonli](https://kordamp.org/ikonli/) with
  Material Design Icons (Apache 2.0).
- Middleware: JacORB, omniORBpy (conda-forge), ActiveMQ Artemis, PostgreSQL, HikariCP, Flyway, Jackson.

The incidents, people and teams of the demo scenario are fictional.
