# Demonstration script (video of 2 to 3 minutes)

The scenario follows the operational narrative of the project: an operator handles a new critical
emergency end to end, the decision engine (Python, CORBA) recommends a team, the Java backend validates
and dispatches it, JMS broadcasts the result, and a radio failure is detected over UDP.
Everything shown is live; only the rescue vehicles are simulated (and labelled as such).

## Preparation (5 minutes before recording)

```powershell
.\scripts\reset-demo.ps1                       # fresh demo scenario (timestamps relative to now)
docker compose ps                              # wait until resqnet-server is (healthy)
.\scripts\start-console.ps1 -User tunis.dispatch     # console 1: Tunis center
.\scripts\start-console.ps1 -User ariana.dispatch    # optional console 2: Ariana center (multi-center)
```

Optional terminals placed next to the console (they prove the distribution on screen):

```powershell
docker logs -f resqnet-decision-engine   # every CORBA request processed by Python
docker logs -f resqnet-field-sim         # dispatch orders received by the simulated units
```

Maximise the Tunis console (1600×900 or larger). Close every toast before recording.

## Script

| Time | Screen | Action | What to say / point out |
|---|---|---|---|
| 0:00 | Overview | — | "RESQNET coordinates the emergency services of three regional centers of Greater Tunis. Five distributed technologies cooperate: RMI, JMS, CORBA, UDP and JNDI." Point at the three status chips (RMI, JMS live, CORBA engine). |
| 0:15 | Overview | Hover the priority queue | "The triage is computed by a Python decision engine reached through CORBA; the live activity is pushed by JMS." |
| 0:30 | Live map | Open *Live map* | Incidents (colour = severity, number = triage rank), field units (colour = status) and coordination centers. "Positions arrive every two seconds over UDP." |
| 0:45 | Rescue teams | Open *Rescue teams* | Status of every team and the health of its radio link (last heartbeat, battery). |
| 0:55 | Report dialog | *Report emergency* → Title "Apartment fire, residents trapped", Fire, **Critical**, quick location **Le Bardo**, 6 victims → *Report emergency* | "The report is an RMI call; the server stores it in PostgreSQL and broadcasts it over JMS": the toast also appears in the Ariana console. |
| 1:15 | Resource allocation | (opened automatically) | "The Java server asks the Python engine, over IIOP, to rank the reachable teams." Show the engine banner: time measured **in Python** and **IIOP round trip measured in Java**. Show the score breakdown of the first team (specialization, response time, readiness, workload, jurisdiction). Show the Python log line in the terminal. |
| 1:40 | Resource allocation | *Dispatch FIR-02* → confirm | "The engine only advises: the Java backend locks the team, checks availability and radio link, records the assignment, then sends the order to the unit through a JMS queue." Toast "dispatched". |
| 1:55 | Live map | Open *Live map* | The unit drives to the incident along the dashed route; the incident is *Dispatched*. Dashboard KPIs updated (teams engaged +1). |
| 2:10 | System monitoring | *Cut radio link* on AMB-02 → confirm | "SIMULATION: this unit's radio stops sending heartbeats." After about 8 s: toast **Radio link lost**, AMB-02 blinks red on the map, its row turns LOST, the telemetry probe turns DEGRADED. |
| 2:30 | Live map / Incidents | — | FIR-02 reports *arrived on scene* (JMS field report): incident status *On scene*, timeline updated. *Restore link* on AMB-02: the gap is counted as lost datagrams. |
| 2:45 | Overview | — | "RMI for commands, JMS for live events and orders, CORBA for the decision engine in Python, UDP for telemetry, JNDI for discovery. Everything persisted in PostgreSQL and started with Docker Compose." |

## Optional sequences (interview or longer video)

- **Mutual aid between centers** (two consoles): in the Ariana console, open *Resource allocation* on the
  flooded underpass, pick a Tunis team tagged *MUTUAL AID* → *Request mutual aid*. The Tunis console is
  notified instantly (JMS selector on `targetCenter`); *Coordination centers* → *Accept and dispatch*.
- **Decision engine outage**: `docker stop resqnet-decision-engine`. The allocation page shows the outage
  and offers manual dispatch; *System monitoring* shows the CORBA probe DOWN. `docker start ...` restores it.
- **Concurrency**: explain `ConcurrentDispatchIT`: 12 operators dispatching the same team at the same
  time produce exactly one assignment (row locks + partial unique index).
- **Broker console**: http://localhost:8161/console shows the RESQNET addresses (topics and queues).
