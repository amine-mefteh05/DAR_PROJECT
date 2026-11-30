"""Pure-Python domain model of the decision engine.

These types are deliberately independent from the CORBA-generated classes so the
decision logic can be unit-tested (and reasoned about) without an ORB. The servant
module converts between the IDL structs and these dataclasses.
"""
from __future__ import annotations

from dataclasses import dataclass
from enum import Enum


class Category(str, Enum):
    FIRE = "FIRE"
    ROAD_ACCIDENT = "ROAD_ACCIDENT"
    FLOOD = "FLOOD"
    NATURAL_DISASTER = "NATURAL_DISASTER"
    MEDICAL_EMERGENCY = "MEDICAL_EMERGENCY"
    HAZMAT = "HAZMAT"
    OTHER = "OTHER"


class TeamType(str, Enum):
    FIRE_BRIGADE = "FIRE_BRIGADE"
    AMBULANCE = "AMBULANCE"
    POLICE = "POLICE"
    SEARCH_RESCUE = "SEARCH_RESCUE"
    HAZMAT_UNIT = "HAZMAT_UNIT"


class TeamState(str, Enum):
    AVAILABLE = "AVAILABLE"
    EN_ROUTE = "EN_ROUTE"
    ON_SCENE = "ON_SCENE"
    RETURNING = "RETURNING"
    OUT_OF_SERVICE = "OUT_OF_SERVICE"


CATEGORY_LABEL = {
    Category.FIRE: "fire",
    Category.ROAD_ACCIDENT: "road accident",
    Category.FLOOD: "flood",
    Category.NATURAL_DISASTER: "natural disaster",
    Category.MEDICAL_EMERGENCY: "medical emergency",
    Category.HAZMAT: "hazardous-materials incident",
    Category.OTHER: "emergency",
}

TEAM_LABEL = {
    TeamType.FIRE_BRIGADE: "Fire brigade",
    TeamType.AMBULANCE: "Ambulance",
    TeamType.POLICE: "Police unit",
    TeamType.SEARCH_RESCUE: "Search & rescue",
    TeamType.HAZMAT_UNIT: "Hazmat unit",
}

SEVERITY_LABEL = {1: "LOW", 2: "MODERATE", 3: "HIGH", 4: "CRITICAL"}


class ValidationError(ValueError):
    """Raised when a request violates the contract; mapped to IDL InvalidRequest."""


@dataclass(frozen=True)
class Point:
    latitude: float
    longitude: float


@dataclass(frozen=True)
class Incident:
    code: str
    category: Category
    severity: int
    location: Point
    estimated_victims: int
    reported_at_ms: int
    center_code: str
    engaged_teams: int


@dataclass(frozen=True)
class Team:
    code: str
    type: TeamType
    state: TeamState
    position: Point
    center_code: str
    crew_size: int
    missions_last_24h: int


@dataclass(frozen=True)
class Factor:
    name: str
    label: str
    weight: float
    normalized: float
    detail: str

    @property
    def contribution(self) -> float:
        """Points (out of 100) this factor adds to the final score."""
        return 100.0 * self.weight * self.normalized


@dataclass(frozen=True)
class Recommendation:
    team_code: str
    score: float
    distance_km: float
    eta_minutes: float
    cross_center: bool
    factors: tuple[Factor, ...]
    rationale: str


@dataclass(frozen=True)
class Advice:
    incident_code: str
    recommendations: tuple[Recommendation, ...]
    suggested_team_count: int
    candidates_evaluated: int
    candidates_excluded: int
    warnings: tuple[str, ...]
    summary: str


@dataclass(frozen=True)
class Priority:
    incident_code: str
    score: float
    rank: int
    rationale: str
