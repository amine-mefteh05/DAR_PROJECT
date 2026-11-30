package com.resqnet.common.model;

import com.resqnet.common.geo.GeoMath;
import java.io.Serializable;
import java.util.Locale;

/** WGS84 coordinates, validated on construction, including when deserialized from RMI or JSON. */
public record GeoPoint(double latitude, double longitude) implements Serializable {

    public GeoPoint {
        if (!Double.isFinite(latitude) || latitude < -90 || latitude > 90) {
            throw new IllegalArgumentException("Latitude must be within [-90, 90]: " + latitude);
        }
        if (!Double.isFinite(longitude) || longitude < -180 || longitude > 180) {
            throw new IllegalArgumentException("Longitude must be within [-180, 180]: " + longitude);
        }
    }

    public double distanceKmTo(GeoPoint other) {
        return GeoMath.haversineKm(this, other);
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "%.5f, %.5f", latitude, longitude);
    }
}
