"""Incident triage: orders active incidents by operational urgency.

    raw   = 0.50 * severity + 0.15 * victims + 0.15 * waiting + 0.20 * coverage_gap
    score = min(100, 100 * raw * category_risk)

    severity      (severity - 1) / 3
    victims       log(1 + victims) / log(1 + 50), capped at 1
    waiting       minutes since report / 60, capped at 1 (older incidents rise)
    coverage_gap  1.0 with no team engaged, 0.4 with one, 0.15 with two or more
"""
from __future__ import annotations

import math
from typing import Iterable

from .model import CATEGORY_LABEL, SEVERITY_LABEL, Category, Incident, Priority, ValidationError
from .scoring import validate_incident

CATEGORY_RISK: dict[Category, float] = {
    Category.FIRE: 1.05,
    Category.HAZMAT: 1.10,
    Category.NATURAL_DISASTER: 1.10,
    Category.FLOOD: 1.05,
    Category.ROAD_ACCIDENT: 1.00,
    Category.MEDICAL_EMERGENCY: 1.00,
    Category.OTHER: 0.95,
}

_VICTIMS_SATURATION = math.log1p(50)


def _coverage_gap(engaged: int) -> float:
    if engaged <= 0:
        return 1.0
    return 0.4 if engaged == 1 else 0.15


def priority_score(incident: Incident, now_ms: int) -> tuple[float, str]:
    severity = (incident.severity - 1) / 3.0
    victims = min(1.0, math.log1p(incident.estimated_victims) / _VICTIMS_SATURATION)
    waiting_min = max(0.0, (now_ms - incident.reported_at_ms) / 60000.0)
    waiting = min(1.0, waiting_min / 60.0)
    gap = _coverage_gap(incident.engaged_teams)
    raw = 0.50 * severity + 0.15 * victims + 0.15 * waiting + 0.20 * gap
    score = round(min(100.0, 100.0 * raw * CATEGORY_RISK[incident.category]), 2)

    engaged = ("no team engaged" if incident.engaged_teams == 0
               else f"{incident.engaged_teams} team(s) engaged")
    rationale = (f"{SEVERITY_LABEL[incident.severity]} {CATEGORY_LABEL[incident.category]}, "
                 f"{incident.estimated_victims} victim(s), waiting {waiting_min:.0f} min, {engaged}")
    return score, rationale


def prioritize(incidents: Iterable[Incident], now_ms: int) -> list[Priority]:
    incidents = list(incidents)
    seen: set[str] = set()
    for incident in incidents:
        validate_incident(incident)
        if incident.code in seen:
            raise ValidationError(f"duplicate incident {incident.code}")
        seen.add(incident.code)

    scored = []
    for incident in incidents:
        score, rationale = priority_score(incident, now_ms)
        scored.append((score, incident, rationale))
    scored.sort(key=lambda item: (-item[0], item[1].reported_at_ms, item[1].code))
    return [Priority(incident.code, score, rank, rationale)
            for rank, (score, incident, rationale) in enumerate(scored, start=1)]
