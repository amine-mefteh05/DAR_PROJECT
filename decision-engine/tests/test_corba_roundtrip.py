"""End-to-end CORBA test: starts the real engine process and calls it over IIOP
through a corbaloc URL, exactly as the Java server does (but with omniORBpy)."""
import os
import socket
import subprocess
import sys
import time

import pytest
from omniORB import CORBA

import resqnet.decision as idl


def _free_port() -> int:
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


@pytest.fixture(scope="module")
def engine():
    port = _free_port()
    env = dict(os.environ, ENGINE_PORT=str(port))
    proc = subprocess.Popen([sys.executable, "-m", "resqnet_engine"], env=env,
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    orb = CORBA.ORB_init([sys.argv[0], "-ORBclientCallTimeOutPeriod", "5000"], CORBA.ORB_ID)
    ref = None
    deadline = time.time() + 20
    while time.time() < deadline:
        try:
            ref = orb.string_to_object(f"corbaloc:iiop:1.2@127.0.0.1:{port}/DecisionEngine")._narrow(idl.DecisionEngine)
            ref.status()
            break
        except CORBA.TRANSIENT:
            time.sleep(0.3)
    else:
        proc.kill()
        pytest.fail("engine did not start: " + (proc.stdout.read() if proc.stdout else ""))
    yield ref
    proc.terminate()
    proc.wait(timeout=10)
    orb.destroy()


def _incident(severity=4):
    return idl.IncidentInfo("INC-2026-0099", idl.FIRE, severity, idl.GeoPoint(36.8092, 10.1340), 6,
                            int(time.time() * 1000) - 120_000, "TUN", 0)


def _team(code, kind, state=idl.AVAILABLE, lon=10.15, center="TUN"):
    return idl.TeamInfo(code, kind, state, idl.GeoPoint(36.81, lon), center, 4, 1)


def test_status_and_version_attribute(engine):
    status = engine.status()
    assert status.engineName == "RESQNET Decision Engine"
    assert "omniORBpy" in status.runtime
    assert engine._get_version() == status.engineVersion


def test_recommend_teams_over_iiop(engine):
    advice = engine.recommendTeams(_incident(), [
        _team("FIR-01", idl.FIRE_BRIGADE, lon=10.16),
        _team("AMB-01", idl.AMBULANCE, lon=10.14),
        _team("FIR-02", idl.FIRE_BRIGADE, state=idl.ON_SCENE),
    ], 5)
    assert advice.incidentCode == "INC-2026-0099"
    assert advice.recommendations[0].teamCode == "FIR-01"
    assert advice.candidatesExcluded == 1
    assert len(advice.recommendations[0].factors) == 5
    assert advice.suggestedTeamCount >= 1


def test_invalid_request_raises_user_exception(engine):
    with pytest.raises(idl.InvalidRequest) as err:
        engine.recommendTeams(_incident(severity=9), [], 3)
    assert "severity" in err.value.reason


def test_prioritize_incidents_over_iiop(engine):
    low = idl.IncidentInfo("INC-A", idl.OTHER, 1, idl.GeoPoint(36.8, 10.1), 0, int(time.time() * 1000), "TUN", 1)
    ranking = engine.prioritizeIncidents([low, _incident()])
    assert [p.incidentCode for p in ranking] == ["INC-2026-0099", "INC-A"]
    assert ranking[0].rank == 1
