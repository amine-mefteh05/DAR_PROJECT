import pytest

from resqnet_engine import triage
from resqnet_engine.model import Category, Incident, Point, ValidationError

NOW = 10_000_000
P = Point(36.80, 10.18)


def inc(code, severity=2, category=Category.OTHER, victims=0, minutes_ago=0, engaged=0):
    return Incident(code, category, severity, P, victims, NOW - minutes_ago * 60_000, "TUN", engaged)


def test_critical_incident_outranks_low_one():
    ranked = triage.prioritize([inc("LOW", severity=1), inc("CRIT", severity=4)], NOW)
    assert [p.incident_code for p in ranked] == ["CRIT", "LOW"]
    assert [p.rank for p in ranked] == [1, 2]


def test_unattended_incident_rises_above_covered_one():
    ranked = triage.prioritize([inc("COVERED", severity=3, engaged=2), inc("ALONE", severity=3)], NOW)
    assert ranked[0].incident_code == "ALONE"


def test_waiting_time_increases_priority():
    fresh, _ = triage.priority_score(inc("A", minutes_ago=0), NOW)
    old, _ = triage.priority_score(inc("B", minutes_ago=45), NOW)
    assert old > fresh


def test_scores_are_bounded_and_explained():
    worst = inc("X", severity=4, category=Category.HAZMAT, victims=500, minutes_ago=600)
    score, rationale = triage.priority_score(worst, NOW)
    assert 0 <= score <= 100
    assert "CRITICAL" in rationale and "no team engaged" in rationale


def test_duplicate_codes_rejected():
    with pytest.raises(ValidationError):
        triage.prioritize([inc("A"), inc("A")], NOW)


def test_empty_input_returns_empty_ranking():
    assert triage.prioritize([], NOW) == []
