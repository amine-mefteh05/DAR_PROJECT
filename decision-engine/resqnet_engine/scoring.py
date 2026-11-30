"""Explainable multi-criteria scoring of rescue teams for an incident.

Every candidate receives a score in [0, 100] computed as a weighted sum of five
normalised factors. The weights depend on the incident severity: the more critical
the incident, the more the response time dominates the decision.

    score = 100 * sum(weight_i * factor_i)        with sum(weight_i) = 1

Factors
    specialization  suitability of the team type for the incident category (matrix)
    response_time   exp(-ETA / scale(severity)), ETA from road distance and team speed
    readiness       state (available vs. redirected while returning) and crew completeness
    workload        1 / (1 + missions_last_24h / 3), spreads effort across teams
    jurisdiction    1.0 for the responsible center, 0.4 for mutual aid from another center

The engine only advises: the Java coordination server re-validates every
assignment (availability, link status, conflicts) before committing it.
"""
from __future__ import annotations

import math
from typing import Iterable, Sequence

from . import geo
from .model import (
    CATEGORY_LABEL,
    SEVERITY_LABEL,
    TEAM_LABEL,
    Advice,
    Category,
    Factor,
    Incident,
    Recommendation,
    Team,
    TeamState,
    TeamType,
    ValidationError,
)

# Suitability of each team type for each incident category, in [0, 1].
SPECIALIZATION: dict[Category, dict[TeamType, float]] = {
    Category.FIRE: {
        TeamType.FIRE_BRIGADE: 1.00, TeamType.AMBULANCE: 0.45, TeamType.POLICE: 0.30,
        TeamType.SEARCH_RESCUE: 0.55, TeamType.HAZMAT_UNIT: 0.50,
    },
    Category.ROAD_ACCIDENT: {
        TeamType.FIRE_BRIGADE: 0.55, TeamType.AMBULANCE: 1.00, TeamType.POLICE: 0.75,
        TeamType.SEARCH_RESCUE: 0.60, TeamType.HAZMAT_UNIT: 0.25,
    },
    Category.FLOOD: {
        TeamType.FIRE_BRIGADE: 0.50, TeamType.AMBULANCE: 0.50, TeamType.POLICE: 0.35,
        TeamType.SEARCH_RESCUE: 1.00, TeamType.HAZMAT_UNIT: 0.30,
    },
    Category.NATURAL_DISASTER: {
        TeamType.FIRE_BRIGADE: 0.60, TeamType.AMBULANCE: 0.70, TeamType.POLICE: 0.40,
        TeamType.SEARCH_RESCUE: 1.00, TeamType.HAZMAT_UNIT: 0.35,
    },
    Category.MEDICAL_EMERGENCY: {
        TeamType.FIRE_BRIGADE: 0.25, TeamType.AMBULANCE: 1.00, TeamType.POLICE: 0.20,
        TeamType.SEARCH_RESCUE: 0.40, TeamType.HAZMAT_UNIT: 0.15,
    },
    Category.HAZMAT: {
        TeamType.FIRE_BRIGADE: 0.60, TeamType.AMBULANCE: 0.40, TeamType.POLICE: 0.30,
        TeamType.SEARCH_RESCUE: 0.40, TeamType.HAZMAT_UNIT: 1.00,
    },
    Category.OTHER: {
        TeamType.FIRE_BRIGADE: 0.55, TeamType.AMBULANCE: 0.60, TeamType.POLICE: 0.60,
        TeamType.SEARCH_RESCUE: 0.60, TeamType.HAZMAT_UNIT: 0.35,
    },
}

# Average urban speed with priority lights, km/h.
CRUISE_SPEED_KMH: dict[TeamType, float] = {
    TeamType.FIRE_BRIGADE: 45.0,
    TeamType.AMBULANCE: 55.0,
    TeamType.POLICE: 60.0,
    TeamType.SEARCH_RESCUE: 45.0,
    TeamType.HAZMAT_UNIT: 40.0,
}

# Time needed before the vehicle actually leaves (minutes).
TURNOUT_MINUTES: dict[TeamState, float] = {
    TeamState.AVAILABLE: 1.5,
    TeamState.RETURNING: 0.5,
}

# Straight-line to road-distance correction for a dense urban network.
ROAD_FACTOR = 1.3

# Decay scale of the response-time factor: critical incidents punish delays harder.
ETA_SCALE_MINUTES = {4: 8.0, 3: 10.0, 2: 14.0, 1: 18.0}

RECOMMENDED_CREW: dict[TeamType, int] = {
    TeamType.FIRE_BRIGADE: 4,
    TeamType.AMBULANCE: 2,
    TeamType.POLICE: 2,
    TeamType.SEARCH_RESCUE: 4,
    TeamType.HAZMAT_UNIT: 3,
}

MUTUAL_AID_JURISDICTION = 0.4

WEIGHTS: dict[int, dict[str, float]] = {
    4: {"specialization": 0.30, "response_time": 0.45, "readiness": 0.10, "workload": 0.05, "jurisdiction": 0.10},
    3: {"specialization": 0.35, "response_time": 0.35, "readiness": 0.10, "workload": 0.08, "jurisdiction": 0.12},
    2: {"specialization": 0.40, "response_time": 0.25, "readiness": 0.10, "workload": 0.10, "jurisdiction": 0.15},
    1: {"specialization": 0.40, "response_time": 0.20, "readiness": 0.10, "workload": 0.12, "jurisdiction": 0.18},
}

DISPATCHABLE_STATES = frozenset({TeamState.AVAILABLE, TeamState.RETURNING})
MAX_RESULTS_LIMIT = 50
LONG_ETA_WARNING_MINUTES = 20.0

STRATEGY = (
    "Weighted multi-criteria scoring: specialization, response time (ETA), readiness, "
    "workload balance and jurisdiction; weights adapt to incident severity"
)


def preferred_type(category: Category) -> TeamType:
    row = SPECIALIZATION[category]
    return max(row, key=row.get)


def validate_incident(incident: Incident) -> None:
    if not incident.code or not incident.code.strip():
        raise ValidationError("incident code is required")
    if incident.severity not in SEVERITY_LABEL:
        raise ValidationError(f"severity must be between 1 and 4, got {incident.severity}")
    if not geo.is_valid(incident.location):
        raise ValidationError(f"invalid incident location for {incident.code}")
    if incident.estimated_victims < 0:
        raise ValidationError("estimated victims cannot be negative")
    if incident.engaged_teams < 0:
        raise ValidationError("engaged teams cannot be negative")


def _validate_candidates(candidates: Sequence[Team]) -> None:
    seen: set[str] = set()
    for team in candidates:
        if not team.code:
            raise ValidationError("team code is required")
        if team.code in seen:
            raise ValidationError(f"duplicate candidate team {team.code}")
        seen.add(team.code)
        if not geo.is_valid(team.position):
            raise ValidationError(f"invalid position for team {team.code}")
        if team.crew_size < 1:
            raise ValidationError(f"team {team.code} must have at least one crew member")
        if team.missions_last_24h < 0:
            raise ValidationError(f"team {team.code} has a negative mission count")


def suggested_team_count(incident: Incident) -> int:
    """Additional teams the engine suggests, after deducting teams already engaged."""
    needed = {1: 1, 2: 1, 3: 2, 4: 3}[incident.severity]
    if incident.estimated_victims >= 5:
        needed += 1
    if incident.estimated_victims >= 20:
        needed += 1
    if incident.category in (Category.NATURAL_DISASTER, Category.HAZMAT) and incident.severity >= 3:
        needed += 1
    needed = min(needed, 6)
    return max(0, needed - incident.engaged_teams)


def score_team(incident: Incident, team: Team) -> Recommendation:
    weights = WEIGHTS[incident.severity]

    straight_km = geo.haversine_km(team.position, incident.location)
    road_km = straight_km * ROAD_FACTOR
    eta = TURNOUT_MINUTES[team.state] + road_km / CRUISE_SPEED_KMH[team.type] * 60.0

    specialization = SPECIALIZATION[incident.category][team.type]
    response = math.exp(-eta / ETA_SCALE_MINUTES[incident.severity])
    crew_ratio = min(1.0, team.crew_size / RECOMMENDED_CREW[team.type])
    readiness = (1.0 if team.state is TeamState.AVAILABLE else 0.75) * crew_ratio
    workload = 1.0 / (1.0 + team.missions_last_24h / 3.0)
    cross_center = team.center_code != incident.center_code
    jurisdiction = MUTUAL_AID_JURISDICTION if cross_center else 1.0

    state_text = "available at base" if team.state is TeamState.AVAILABLE else "redirected while returning"
    factors = (
        Factor("specialization", "Specialization", weights["specialization"], specialization,
               f"{TEAM_LABEL[team.type]} for a {CATEGORY_LABEL[incident.category]}: {specialization:.0%} match"),
        Factor("response_time", "Response time", weights["response_time"], response,
               f"ETA {eta:.1f} min over {road_km:.1f} km"),
        Factor("readiness", "Readiness", weights["readiness"], readiness,
               f"{state_text}, crew {team.crew_size}/{RECOMMENDED_CREW[team.type]}"),
        Factor("workload", "Workload balance", weights["workload"], workload,
               f"{team.missions_last_24h} mission(s) in the last 24 h"),
        Factor("jurisdiction", "Jurisdiction", weights["jurisdiction"], jurisdiction,
               f"mutual aid from {team.center_code} to {incident.center_code}" if cross_center
               else f"same coordination center ({team.center_code})"),
    )
    score = round(sum(f.contribution for f in factors), 2)
    return Recommendation(
        team_code=team.code,
        score=score,
        distance_km=round(road_km, 2),
        eta_minutes=round(eta, 1),
        cross_center=cross_center,
        factors=factors,
        rationale=_rationale(team, specialization, eta, road_km, cross_center),
    )


def _rationale(team: Team, specialization: float, eta: float, road_km: float, cross_center: bool) -> str:
    if specialization >= 0.9:
        fit = "specialised unit"
    elif specialization >= 0.5:
        fit = "suitable support unit"
    else:
        fit = "limited suitability"
    parts = [f"{TEAM_LABEL[team.type]} ({fit})", f"ETA {eta:.0f} min for {road_km:.1f} km"]
    if team.state is TeamState.RETURNING:
        parts.append("redirected while returning to base")
    if cross_center:
        parts.append(f"requires mutual aid from {team.center_code}")
    if team.missions_last_24h >= 3:
        parts.append(f"high workload ({team.missions_last_24h} missions/24 h)")
    return "; ".join(parts)


def _warnings(incident: Incident, ranked: Sequence[Recommendation], teams: dict[str, Team],
              suggested: int) -> list[str]:
    warnings: list[str] = []
    if not ranked:
        warnings.append("No dispatchable team: every candidate is engaged or out of service.")
        return warnings
    best_spec = max(SPECIALIZATION[incident.category][teams[r.team_code].type] for r in ranked)
    if best_spec < 0.8:
        wanted = TEAM_LABEL[preferred_type(incident.category)].lower()
        warnings.append(f"No {wanted} available: recommendations rely on support units.")
    if all(r.cross_center for r in ranked):
        warnings.append(f"No team of {incident.center_code} is available: mutual aid is required.")
    fastest = min(r.eta_minutes for r in ranked)
    if fastest > LONG_ETA_WARNING_MINUTES:
        warnings.append(f"Fastest arrival is {fastest:.0f} min away: consider reinforcement.")
    if suggested > len(ranked):
        warnings.append(f"{suggested} more team(s) advised but only {len(ranked)} can be dispatched.")
    return warnings


def recommend(incident: Incident, candidates: Iterable[Team], max_results: int) -> Advice:
    """Ranks dispatchable candidates for an incident. Pure function, no side effects."""
    validate_incident(incident)
    candidates = list(candidates)
    if not 1 <= max_results <= MAX_RESULTS_LIMIT:
        raise ValidationError(f"maxResults must be between 1 and {MAX_RESULTS_LIMIT}")
    _validate_candidates(candidates)

    eligible = [t for t in candidates if t.state in DISPATCHABLE_STATES]
    excluded = len(candidates) - len(eligible)
    ranked = sorted((score_team(incident, t) for t in eligible),
                    key=lambda r: (-r.score, r.eta_minutes, r.team_code))
    suggested = suggested_team_count(incident)
    warnings = _warnings(incident, ranked, {t.code: t for t in eligible}, suggested)

    top = tuple(ranked[:max_results])
    severity = SEVERITY_LABEL[incident.severity]
    if top:
        best = top[0]
        summary = (f"{severity} {CATEGORY_LABEL[incident.category]}: dispatch {best.team_code} first "
                   f"(score {best.score:.0f}/100, ETA {best.eta_minutes:.0f} min); "
                   f"{suggested} team(s) advised in total.")
    else:
        summary = f"{severity} {CATEGORY_LABEL[incident.category]}: no team can be dispatched right now."

    return Advice(
        incident_code=incident.code,
        recommendations=top,
        suggested_team_count=suggested,
        candidates_evaluated=len(eligible),
        candidates_excluded=excluded,
        warnings=tuple(warnings),
        summary=summary,
    )
