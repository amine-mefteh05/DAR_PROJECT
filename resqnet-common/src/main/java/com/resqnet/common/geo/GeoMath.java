package com.resqnet.common.geo;

import com.resqnet.common.model.GeoPoint;

/** Spherical-earth helpers, accurate enough at city scale. */
public final class GeoMath {

    public static final double EARTH_RADIUS_KM = 6371.0088;

    private GeoMath() {
    }

    public static double haversineKm(GeoPoint a, GeoPoint b) {
        double lat1 = Math.toRadians(a.latitude());
        double lat2 = Math.toRadians(b.latitude());
        double dLat = lat2 - lat1;
        double dLon = Math.toRadians(b.longitude() - a.longitude());
        double h = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.pow(Math.sin(dLon / 2), 2);
        return 2 * EARTH_RADIUS_KM * Math.asin(Math.min(1.0, Math.sqrt(h)));
    }

    /** Initial bearing from {@code from} to {@code to}, in degrees clockwise from north. */
    public static double bearingDeg(GeoPoint from, GeoPoint to) {
        double lat1 = Math.toRadians(from.latitude());
        double lat2 = Math.toRadians(to.latitude());
        double dLon = Math.toRadians(to.longitude() - from.longitude());
        double y = Math.sin(dLon) * Math.cos(lat2);
        double x = Math.cos(lat1) * Math.sin(lat2) - Math.sin(lat1) * Math.cos(lat2) * Math.cos(dLon);
        return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
    }

    /** Moves from {@code from} towards {@code to} by at most {@code km}; returns {@code to} when it is closer. */
    public static GeoPoint moveTowards(GeoPoint from, GeoPoint to, double km) {
        double total = haversineKm(from, to);
        if (total <= km || total == 0) {
            return to;
        }
        double f = km / total;
        return new GeoPoint(
                from.latitude() + (to.latitude() - from.latitude()) * f,
                from.longitude() + (to.longitude() - from.longitude()) * f);
    }
}
