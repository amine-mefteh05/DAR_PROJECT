# Tests

RESQNET is tested at three levels: **automated tests** (76: 51 Java, 25 Python), an **end-to-end check**
that drives the running Docker stack through every protocol, and **failure experiments** on the running
stack. Nothing in the distributed tests is mocked: they use real PostgreSQL, a real Artemis broker, the real
Python engine over IIOP, real RMI and UDP sockets.

## 1. Running the tests

| What | Command | Needs |
|---|---|---|
| Everything automated (Java + Python) | `.\scripts\run-tests.ps1` (or `scripts/run-tests.sh`) | JDK 21, Docker |
| Java unit tests only | `.\mvnw.cmd test` | JDK 21 |
| Java unit + integration tests | `.\mvnw.cmd verify` | JDK 21, Docker (Testcontainers) |
| One integration test | `.\mvnw.cmd -pl resqnet-server -am verify -Dit.test=CorbaInteropIT -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false` | JDK 21, Docker |
| Python engine tests | `docker build --no-cache-filter test -f decision-engine/Dockerfile --target test .` | Docker |
| End-to-end check of the running stack | `.\scripts\start-backend.ps1` then `.\scripts\e2e-check.ps1` (or `.sh`) | JDK 21, Docker |

Testcontainers starts `postgres:17.12-alpine` and builds the decision-engine image from
`decision-engine/Dockerfile`; Artemis runs embedded in the test JVM. The console tests start the JavaFX
toolkit without opening a window; on a machine without a display they are reported as skipped.

## 2. Inventory

### resqnet-common (17 unit tests)

| Class | Tests |
|---|---|
| `VersionTest` (1) | the product version is stamped into the build from the POM (no hard-coded version anywhere) |
| `HeartbeatCodecTest` (7) | round trip of every field; decoding at an offset of a larger buffer; **tampered payload rejected**; **datagram signed with another secret rejected**; validly signed but out-of-range content rejected; garbage and oversized datagrams rejected; weak secrets refused |
| `LiveEventTest` (3) | JSON round trip with typed payload; payload must match the declared event type; **JMS selectors reject injection** |
| `DomainRulesTest` (6) | only documented manual incident transitions; only idle or returning teams are dispatchable; haversine distance against a known value; movement never overshoots; invalid coordinates rejected; DTOs survive Java serialization as used by RMI |

### resqnet-server (7 unit tests, 22 integration tests)

| Class | Tests |
|---|---|
| `IdlMappingTest` (3) | Java enums (incident categories, team types, team states) map by name onto the IDL enumerators |
| `AgentLinkRegistryTest` (4) | first heartbeat brings a link online; **silence longer than the timeout is detected** and recovery reported; replayed or stale packets rejected; a restarted unit starts a new sequence |
| `CorbaInteropIT` (5) | **Java (JacORB) → Python (omniORBpy) over IIOP**, engine built from the project's Dockerfile: status served by the Python runtime; structured recommendation travels both ways; Python user exception caught as a typed Java exception; triage ranks incidents by urgency; unreachable engine fails fast with `ServiceUnavailableException` |
| `RmiEndToEndIT` (3) | operator workflow through **JNDI-discovered remote services over TCP**; business exceptions cross the wire with their type; **deserialization filter only accepts contract classes** |
| `JmsGatewayIT` (3) | events published as JSON on their topic with selector properties; **dispatch orders reach only the addressed unit** (queue + selector); **failed field report rolled back and redelivered** (transacted session) |
| `HeartbeatReceiverIT` (2) | authentic heartbeats over a real UDP socket keep the link online and silence is detected; forged datagrams rejected without affecting the link |
| `IncidentLifecycleIT` (7) | full mission lifecycle persisted, audited and broadcast; Java backend rejects dispatches the engine cannot judge; centers cannot modify other centers' incidents; invalid reports and illegal transitions rejected; mutual aid accepted by the owning center dispatches the borrowed team; **engine outage reported and manual dispatch still works**; cancelling the last assignment puts the incident back in the queue |
| `ConcurrentDispatchIT` (2) | **12 operators dispatch the same team simultaneously: exactly one assignment** (row locks); the database constraint rejects a second active assignment even without application checks |

### resqnet-field-sim (2 unit tests)

| Class | Tests |
|---|---|
| `FieldUnitTest` (2) | a dispatched unit drives to the incident then back to base; a cut radio link suppresses heartbeats but keeps counting sequence numbers (so the server can measure the gap) |

### resqnet-console (3 unit tests)

| Class | Tests |
|---|---|
| `ConsoleStateTest` (3) | a stale JMS event never overwrites a newer version; **an RMI snapshot requested before newer JMS events never rolls them back** (subscribe-then-snapshot), while a later resync stays authoritative; journal alerts raise notifications without duplicating the targeted mutual-aid notification |

### decision-engine (25 Python tests)

| File | Tests |
|---|---|
| `test_scoring.py` (15) | specialised nearby team ranks first; scores explainable and consistent (factors sum to the score); engaged and out-of-service teams excluded; mutual aid penalised but still proposed; warnings when only other centers can help; critical incidents weight response time more; workload balances equivalent teams; suggested team count; result limit; no candidate → warning, not error; 5 invalid requests rejected |
| `test_triage.py` (6) | critical outranks low; unattended incident rises above a covered one; waiting time increases priority; bounded, explained scores; duplicate codes rejected; empty input |
| `test_corba_roundtrip.py` (4) | **omniORBpy client → engine process over IIOP**: status and version attribute; `recommendTeams`; `InvalidRequest` user exception; `prioritizeIncidents` |

## 3. Latest results (1 December 2026, release 1.1.0)

Environment: Windows 11 Pro, JDK 21.0.13 (Temurin), Maven 3.10.2 (wrapper), Docker Desktop (engine 29.2.0).

| Suite | Result |
|---|---|
| `mvnw verify` (all Java modules, version 1.1.0) | **51 tests, 0 failures, 0 errors, 0 skipped**; BUILD SUCCESS in 56 s |
| Python (`--no-cache-filter test`, pytest really executed) | **25 passed** in 0.49 s |
| End-to-end check against the 1.1.0 Docker images (server and simulator rebuilt, decision engine 1.0.0) | **PASSED** in 74 s (output below) |

```text
RESQNET end-to-end check against rmi://localhost:1099
[ 1] RMI      signed in as tunis.dispatch; remote services looked up through JNDI
[ 2] JMS      subscribed to the incident, assignment and alert topics (JNDI lookups)
[ 3] RMI+JMS  reported INC-2026-0107; INCIDENT_CREATED received on the incidents topic
[ 4] CORBA    Python engine ranked FIR-02 first (73.1/100) among 10 candidates; engine 0.87 ms, IIOP round trip 6.38 ms
[ 5] RMI+JMS  dispatched FIR-02 (assignment #17); validated by the Java server, order sent on the dispatch queue
[ 6] JMS+UDP  FIR-02 drove to the scene in 30 s (27 UDP heartbeats received) and reported its arrival over JMS
[ 7] UDP      SIMULATION: radio of AMB-02 cut; declared LOST 7 s later (8 s heartbeat timeout), alert broadcast over JMS
[ 8] UDP      AMB-02 back online; 4 missed heartbeat(s) measured from the sequence numbers
[ 9] RMI+JMS  INC-2026-0107 resolved; FIR-02 drove back and is available again after 31 s
[10] Health   PostgreSQL, Artemis, decision engine, RMI registry and UDP telemetry probes are healthy
END-TO-END CHECK PASSED in 74 s (16 live events received over JMS)
```

(Simulated time runs 8× faster than real time, hence the short drives. The radio loss is declared 8 s
after the unit's last heartbeat, which can be slightly less than 8 s after the cut command.)

The redesigned console was also checked visually on live data with the screenshot tour: every screen at
1440 × 900; the overview, incidents, teams, allocation, sign-in and report form at the 1200 × 760 minimum;
the overview at 1920 × 1080. A selection of these captures is in [screenshots](screenshots).

## 4. Failure experiments on the running stack

| Experiment | Observed behaviour |
|---|---|
| **Decision engine unreachable** (JacORB client, proof of concept) | `org.omg.CORBA.TRANSIENT` (completed: NO) after 95 ms, mapped to `ServiceUnavailableException`; covered automatically by `CorbaInteropIT` and `IncidentLifecycleIT`. |
| **Database stopped for 25 s** (`docker stop resqnet-postgres`) | Health probe: "PostgreSQL database is now DOWN" about 7 s after the stop, broadcast over JMS; an RMI sign-in during the outage failed after the 5 s pool timeout with `ServiceUnavailableException: The database is unavailable, please retry in a moment`; after `docker start`, the probe reported UP and the next sign-in succeeded in 72 ms, without restarting the server. |
| **Database container recreated** (`docker compose rm -s -f postgres` then `up -d postgres`) | New container, same named volume: 18 incidents and 18 assignments before and after; the server's pool discarded the terminated connections and reconnected by itself. |
| **Radio link cut** (simulation) | See steps 7–8 above: LOST after 8 s, alert to every center, gap measured on recovery. |
| **Console started while events are published** | Before the fix, an incident reported during the console's sign-in appeared only after the 30 s resync; with subscribe-then-snapshot it appears immediately (verified by capture: INC-2026-0107 at triage rank 2 on the dashboard right after sign-in), and `ConsoleStateTest` guards the merge rules. |
