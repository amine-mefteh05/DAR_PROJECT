"""Geodesic helpers."""
from __future__ import annotations

import math

from .model import Point

EARTH_RADIUS_KM = 6371.0088


def haversine_km(a: Point, b: Point) -> float:
    """Great-circle distance between two WGS84 points, in kilometres."""
    lat1, lat2 = math.radians(a.latitude), math.radians(b.latitude)
    dlat = lat2 - lat1
    dlon = math.radians(b.longitude - a.longitude)
    h = math.sin(dlat / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin(dlon / 2) ** 2
    return 2 * EARTH_RADIUS_KM * math.asin(min(1.0, math.sqrt(h)))


def is_valid(p: Point) -> bool:
    return (
        math.isfinite(p.latitude)
        and math.isfinite(p.longitude)
        and -90.0 <= p.latitude <= 90.0
        and -180.0 <= p.longitude <= 180.0
    )
