# Demonstration script (video of 2 to 3 minutes)

The scenario follows the operational narrative of the project: an operator handles a new critical
incident end to end, the decision engine (Python, CORBA) recommends a team, the Java backend validates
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

Maximise the Tunis console (1440 × 900 or larger). Close every notification before recording.

## Script

| Time | Screen | Action | What to say / point out |
|---|---|---|---|
| 0:00 | Overview | – | "RESQNET coordinates the emergency services of three regional centers of Greater Tunis. Five distributed technologies cooperate: RMI, JMS, CORBA, UDP and JNDI." Point at the figures (open incidents, awaiting dispatch, teams available) and at "All systems operational" in the top bar. |
| 0:15 | Overview | Point at *Incidents requiring attention* | "Incidents are ranked by priority. The ranking comes from a Python decision engine reached through CORBA; the activity list below is pushed live over JMS." |
| 0:30 | Map | Open *Map* | Incidents are circles coloured by severity (dashed ring: no team yet), teams are squares coloured by state, black squares are the centers. "Positions arrive every two seconds over UDP." |
| 0:45 | Rescue teams | Open *Rescue teams* | Teams grouped as available, committed and unavailable, with radio contact and battery reported by each unit. |
| 0:55 | Report form | *Report incident* → "Apartment fire, residents trapped", Fire, **Critical**, location **Le Bardo**, 6 casualties → *Report incident* | "The report is an RMI call; the server stores it in PostgreSQL and broadcasts it over JMS": the notification also appears in the Ariana console. |
| 1:15 | Resource allocation | (opens automatically) | "The Java server asks the Python engine, over IIOP, to rank the teams able to reach the incident." Read the reason of the first team, show *Why FIR-02 is proposed* (specialization, response time, readiness, workload, jurisdiction). Hover the footnote: time measured in Python and IIOP round trip measured in Java. Show the Python log line. |
| 1:40 | Resource allocation | *Dispatch* on FIR-02 → confirm | "The engine only advises: the Java backend locks the team, checks availability and radio contact, records the assignment, then sends the order to the unit through a JMS queue." |
| 1:55 | Map | Open *Map* | FIR-02 drives to the incident along the dashed route; the incident is *Dispatched*. On the overview, *Teams committed* has increased. |
| 2:10 | System monitoring | *Field units: UDP telemetry* → *Cut link* on AMB-02 → confirm | "SIMULATION: this unit's radio stops sending heartbeats." After about 8 s: notification **Signal lost**, top bar **Unit tracking degraded**, AMB-02 red on the map and listed under *Needs attention* in *Rescue teams*. |
| 2:30 | Map / Incidents | – | FIR-02 reports its arrival (JMS field report): the incident becomes *On scene*, the timeline is updated. Back on *System monitoring*, *Restore link* on AMB-02: the missed heartbeats are counted. |
| 2:45 | System monitoring | – | "The technical view: RMI, JMS, CORBA over IIOP, UDP and the database, each probed every 5 s, with their traffic. Operators never need it: their screens speak in operational terms." |

## Optional sequences (interview or longer video)

- **Mutual aid between centers** (two consoles): in the Ariana console, open *Resource allocation* on the
  flooded underpass and choose a Tunis team tagged *Mutual aid* → *Request aid*. The Tunis console is
  notified instantly (JMS selector on `targetCenter`); in *Centers*, *Accept and dispatch*.
- **Decision engine outage**: `docker stop resqnet-decision-engine`. The top bar shows "Recommendations
  unavailable", the allocation page offers manual dispatch, and *System monitoring* shows the decision
  engine *Down*. `docker start resqnet-decision-engine` restores it.
- **Concurrency**: explain `ConcurrentDispatchIT`: 12 operators dispatching the same team at the same
  time produce exactly one assignment (row locks + partial unique index).
- **Responsive layout**: resize the window down to 1200 × 760: the overview's figures wrap on two rows and
  its columns stack in order of importance.
- **Broker console**: http://localhost:8161/console shows the RESQNET addresses (topics and queues).
