# CORBA interoperability: Java (JacORB) ↔ Python (omniORBpy)

RESQNET's decision engine is an independent **Python** program; the coordination server, written in
**Java**, calls it through **CORBA** over standard **IIOP**. Both sides are generated from the same IDL
file, [`idl/resqnet.idl`](../idl/resqnet.idl). Nothing is simulated: every recommendation shown in the
console is computed in the Python process and travels as GIOP messages over TCP.

## 1. ORB selection

| Candidate | Result |
|---|---|
| **JacORB 3.9** (Java) | Selected. Works on JDK 21 as a library with `jacorb-omgapi`. Its `org.jacorb.orb.Reference` extends `javax.rmi.CORBA.Stub`, removed from the JDK in Java 11: the standalone `jboss-rmi-api_1.0_spec` jar restores that package. IDL compiled at build time by the JacORB IDL compiler (`idlj-maven-plugin`). |
| JDK built-in ORB | Not available (removed in Java 11). |
| **omniORBpy 4.3.5** (Python) | Selected. Debian/Ubuntu no longer package `python3-omniorb` (verified on Debian 12/13 and Ubuntu 22.04/24.04), so the engine image installs the maintained **conda-forge** build (`micromamba`, Python 3.12). The same package exists for Windows (`win-64`) for a native run. |
| C++ omniORB | Packaged by Debian, but a C++ engine would be much more verbose for the scoring logic; kept as fallback, not needed. |

## 2. Proof of concept (performed before building the system)

A minimal IDL exercising every construct used later (enum, nested struct, `sequence<struct>` containing
a `sequence<string>`, `boolean`, `long long`, readonly attribute, user exception) was compiled with both
IDL compilers. A Python server running in Docker was called from a JacORB client on JDK 21:

```
ORB implementation: org.jacorb.orb.ORB on Java 21.0.13.1
Remote version attribute: poc-engine/1.0 Python 3.12.16 omniORBpy 4.3.5
  FIRE-01  score= 33,800 reasons=distance=1.96km, teamLevel=HIGH, incidentSeverity=CRITICAL, ...
User exception propagated across languages: InvalidRequest(reason="no candidate teams supplied")
```

Findings applied to the real contract:

1. **IDL identifiers are case-insensitive within a scope.** A member `score` inside `struct Score`, or a
   parameter `severity` of type `Severity`, is rejected by the JacORB compiler. The production IDL never
   reuses a type name for a member or parameter, and enumerators (which live in the module scope) are all
   distinct (`HAZMAT` vs `HAZMAT_UNIT`).
2. **Addressing.** The servant is activated in omniORB's *INS POA* under the fixed key `DecisionEngine`.
   Clients use the standard Interoperable Naming Service URL
   `corbaloc:iiop:1.2@host:1050/DecisionEngine`, so no IOR carrying a container-internal IP address is ever
   exchanged: the engine is reachable from other containers (`decision-engine:1050`) and from the host
   (`localhost:1050`) through Docker port mapping.
3. **Failure semantics.** With `jacorb.retries=0`, an unreachable engine raises
   `org.omg.CORBA.TRANSIENT (COMPLETED_NO)` after about **0.1 s**; the server maps every ORB system
   exception to a `ServiceUnavailableException` and the console switches to manual dispatch.
4. **Docker build.** The engine Dockerfile creates its work directory explicitly and declares the test stage
   after the runtime stage, so it also builds with the legacy builder used by Testcontainers.

## 3. The contract

```idl
interface DecisionEngine {
  readonly attribute string version;
  EngineStatus status();
  AllocationAdvice recommendTeams(in IncidentInfo incident, in TeamInfoSeq candidates, in short maxResults)
    raises (InvalidRequest);
  PrioritySeq prioritizeIncidents(in IncidentInfoSeq incidents)
    raises (InvalidRequest);
};
```

`AllocationAdvice` carries, for each recommended team, a score (0–100), distance, ETA, a cross-center
flag, a human-readable rationale and the **five score factors** (name, weight, normalised value, detail)
so that the console can explain every recommendation.

The Java enums (`IncidentCategory`, `TeamType`, `TeamStatus`) are declared in the same order as the IDL
enums; `IdlMappingTest` fails the build if a constant does not map to the IDL enumerator of the same name.

## 4. Decision model (Python, `decision-engine/resqnet_engine/scoring.py`)

```
score = 100 × Σ weightᵢ × factorᵢ        (weights depend on severity and sum to 1)

specialization  suitability matrix team type × incident category
response_time   exp(-ETA / scale(severity)),  ETA = turnout + road distance / speed
readiness       available (1.0) or redirected while returning (0.75) × crew completeness
workload        1 / (1 + missions in the last 24 h / 3)
jurisdiction    1.0 same center, 0.4 mutual aid from another center
```

Critical incidents weight the response time at 45 %, low-severity ones at 20 %. The engine also suggests
how many teams to send and produces warnings (no specialised unit available, mutual aid required, long
ETA). Triage (`triage.py`) combines severity, victims, waiting time and coverage gap, with a category risk
factor. **The engine only advises**: availability, radio link, ownership and conflicts are validated by
the Java server inside a database transaction.

## 5. How to verify the interoperability

Automated (both run real IIOP traffic):

```powershell
# Java client (JacORB) -> Python server built from the project's Dockerfile (Testcontainers)
.\mvnw.cmd -pl resqnet-server -am verify -Dit.test=CorbaInteropIT -Dtest=IdlMappingTest -Dsurefire.failIfNoSpecifiedTests=false
# Python client (omniORBpy) -> Python server process: tests/test_corba_roundtrip.py
docker build -f decision-engine/Dockerfile --target test .
```

Manual, with the stack running:

1. `docker logs -f resqnet-decision-engine` shows one line per request, e.g.
   `recommendTeams INC-2026-0107 FIRE sev=4 candidates=10 excluded=6 -> FIR-02 (73.1) in 0.30 ms`.
2. In the console, *Resource allocation* names the engine version under the recommendations; hovering that
   line shows the time measured **inside Python** and the **round trip measured in Java**, and the
   "Why ... is proposed" panel shows the factor breakdown. *System monitoring* lists every ranking with its
   IIOP round trip in the event journal.
3. `docker stop resqnet-decision-engine`: the next request shows "Recommendations unavailable" and the
   manual-dispatch fallback; *System monitoring* turns the CORBA probe DOWN within 5 s.
   `docker start resqnet-decision-engine` restores it automatically.
