package com.saferoute.routing.dto;

import java.util.List;

public record RouteCandidate(
        String providerName,
        String profile,
        double distanceMeters,
        double durationSeconds,
        String geometryGeoJson,
        List<GeoPoint> points
) {
}
