import math

import pytest

from resqnet_engine import scoring
from resqnet_engine.model import Category, Incident, Point, Team, TeamState, TeamType, ValidationError

BARDO = Point(36.8092, 10.1340)


def incident(category=Category.FIRE, severity=4, victims=0, engaged=0, center="TUN", location=BARDO):
    return Incident("INC-TEST-1", category, severity, location, victims, 0, center, engaged)


def team(code, kind=TeamType.FIRE_BRIGADE, state=TeamState.AVAILABLE, km_east=1.0, center="TUN",
         crew=4, missions=0):
    # ~0.0112 degrees of longitude per km at Tunis latitude
    return Team(code, kind, state, Point(BARDO.latitude, BARDO.longitude + km_east * 0.0112), center, crew, missions)


def test_specialised_nearby_team_ranks_first():
    advice = scoring.recommend(incident(), [
        team("AMB-01", TeamType.AMBULANCE, km_east=0.5, crew=2),
        team("FIR-01", TeamType.FIRE_BRIGADE, km_east=2.0),
        team("POL-01", TeamType.POLICE, km_east=0.3, crew=2),
    ], 5)
    assert [r.team_code for r in advice.recommendations][0] == "FIR-01"
    assert advice.recommendations[0].score > advice.recommendations[1].score


def test_scores_are_explainable_and_consistent():
    advice = scoring.recommend(incident(), [team("FIR-01", km_east=3.0)], 3)
    rec = advice.recommendations[0]
    assert {f.name for f in rec.factors} == {"specialization", "response_time", "readiness", "workload", "jurisdiction"}
    assert math.isclose(sum(f.weight for f in rec.factors), 1.0, abs_tol=1e-9)
    assert math.isclose(rec.score, sum(f.contribution for f in rec.factors), abs_tol=0.01)
    assert all(0.0 <= f.normalized <= 1.0 for f in rec.factors)
    assert "ETA" in rec.rationale


def test_engaged_and_out_of_service_teams_are_excluded():
    advice = scoring.recommend(incident(), [
        team("FIR-01", state=TeamState.EN_ROUTE),
        team("FIR-02", state=TeamState.ON_SCENE),
        team("FIR-03", state=TeamState.OUT_OF_SERVICE),
        team("FIR-04", state=TeamState.RETURNING, km_east=4.0),
    ], 5)
    assert [r.team_code for r in advice.recommendations] == ["FIR-04"]
    assert advice.candidates_excluded == 3
    assert advice.candidates_evaluated == 1


def test_mutual_aid_is_penalised_but_still_proposed():
    advice = scoring.recommend(incident(center="TUN"), [
        team("FIR-09", center="ARI", km_east=1.0),
        team("FIR-01", center="TUN", km_east=1.0),
    ], 5)
    first, second = advice.recommendations
    assert first.team_code == "FIR-01" and not first.cross_center
    assert second.team_code == "FIR-09" and second.cross_center
    assert "mutual aid" in second.rationale


def test_warns_when_only_other_centers_can_help():
    advice = scoring.recommend(incident(center="TUN"), [team("FIR-09", center="ARI")], 5)
    assert any("mutual aid is required" in w for w in advice.warnings)


def test_critical_incidents_weight_response_time_more_than_low_ones():
    near_generalist = team("POL-01", TeamType.POLICE, km_east=0.5, crew=2)
    far_specialist = team("AMB-01", TeamType.AMBULANCE, km_east=9.0, crew=2)
    low = scoring.recommend(incident(Category.ROAD_ACCIDENT, severity=1), [near_generalist, far_specialist], 2)
    critical = scoring.recommend(incident(Category.ROAD_ACCIDENT, severity=4), [near_generalist, far_specialist], 2)
    gap_low = {r.team_code: r.score for r in low.recommendations}
    gap_critical = {r.team_code: r.score for r in critical.recommendations}
    # proximity matters more for a critical incident: the near team gains relative ground
    assert (gap_critical["POL-01"] - gap_critical["AMB-01"]) > (gap_low["POL-01"] - gap_low["AMB-01"])


def test_workload_balances_equivalent_teams():
    advice = scoring.recommend(incident(), [
        team("FIR-01", km_east=1.0, missions=6),
        team("FIR-02", km_east=1.0, missions=0),
    ], 2)
    assert advice.recommendations[0].team_code == "FIR-02"


def test_suggested_team_count_accounts_for_victims_and_engaged_teams():
    assert scoring.suggested_team_count(incident(severity=4, victims=6)) == 4
    assert scoring.suggested_team_count(incident(severity=4, victims=6, engaged=3)) == 1
    assert scoring.suggested_team_count(incident(severity=1, engaged=2)) == 0


def test_max_results_limits_output():
    teams = [team(f"FIR-{i:02d}", km_east=i) for i in range(1, 8)]
    assert len(scoring.recommend(incident(), teams, 3).recommendations) == 3


def test_no_candidate_produces_warning_not_error():
    advice = scoring.recommend(incident(), [], 3)
    assert advice.recommendations == ()
    assert advice.warnings


@pytest.mark.parametrize("bad", [
    lambda: scoring.recommend(incident(severity=7), [], 3),
    lambda: scoring.recommend(incident(location=Point(123.0, 10.0)), [], 3),
    lambda: scoring.recommend(incident(), [team("FIR-01"), team("FIR-01")], 3),
    lambda: scoring.recommend(incident(), [team("FIR-01", crew=0)], 3),
    lambda: scoring.recommend(incident(), [team("FIR-01")], 0),
])
def test_invalid_requests_are_rejected(bad):
    with pytest.raises(ValidationError):
        bad()
