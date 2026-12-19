package com.saferoute.routing.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.routing.dto.GeoPoint;
import com.saferoute.routing.dto.RouteCalculationRequest;
import com.saferoute.routing.dto.RouteCandidate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Deterministic development/CI routing adapter. Must never be used in production.
 */
@Component
public class DevMockRoutingAdapter implements RoutingProvider {

    private static final double EARTH_RADIUS_M = 6_371_000.0;
    private final ObjectMapper objectMapper;

    public DevMockRoutingAdapter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public String providerName() {
        return "dev-mock";
    }

    @Override
    public List<RouteCandidate> calculateRoutes(RouteCalculationRequest request) {
        double baseDist = Math.max(250.0, haversineMeters(
                request.originLat(), request.originLng(),
                request.destinationLat(), request.destinationLng()));
        double speedMps = "driving".equalsIgnoreCase(request.profile()) ? 9.5 : 1.35;

        // Route 1: Direct balanced path
        List<GeoPoint> directPts = List.of(
                new GeoPoint(request.originLat(), request.originLng()),
                new GeoPoint((request.originLat() + request.destinationLat()) / 2.0,
                        (request.originLng() + request.destinationLng()) / 2.0),
                new GeoPoint(request.destinationLat(), request.destinationLng())
        );
        RouteCandidate direct = new RouteCandidate(
                providerName(), request.profile(),
                Math.round(baseDist * 1.12), Math.round((baseDist * 1.12) / speedMps),
                toGeoJson(directPts), directPts
        );

        // Route 2: Slightly longer alternative
        double latOffset = 0.0025;
        List<GeoPoint> alt1Pts = List.of(
                new GeoPoint(request.originLat(), request.originLng()),
                new GeoPoint((request.originLat() + request.destinationLat()) / 2.0 + latOffset,
                        (request.originLng() + request.destinationLng()) / 2.0),
                new GeoPoint(request.destinationLat(), request.destinationLng())
        );
        RouteCandidate alt1 = new RouteCandidate(
                providerName(), request.profile(),
                Math.round(baseDist * 1.24), Math.round((baseDist * 1.24) / speedMps),
                toGeoJson(alt1Pts), alt1Pts
        );

        // Route 3: Secondary southern corridor
        List<GeoPoint> alt2Pts = List.of(
                new GeoPoint(request.originLat(), request.originLng()),
                new GeoPoint((request.originLat() + request.destinationLat()) / 2.0 - latOffset,
                        (request.originLng() + request.destinationLng()) / 2.0),
                new GeoPoint(request.destinationLat(), request.destinationLng())
        );
        RouteCandidate alt2 = new RouteCandidate(
                providerName(), request.profile(),
                Math.round(baseDist * 1.31), Math.round((baseDist * 1.31) / speedMps),
                toGeoJson(alt2Pts), alt2Pts
        );

        int limit = request.maxAlternatives() != null && request.maxAlternatives() > 0
                ? Math.min(3, request.maxAlternatives()) : 3;
        return List.of(direct, alt1, alt2).subList(0, limit);
    }

    @Override
    public boolean isHealthy() {
        return true;
    }

    private String toGeoJson(List<GeoPoint> pts) {
        List<List<Double>> coords = pts.stream()
                .map(p -> List.of(p.lng(), p.lat()))
                .toList();
        try {
            return objectMapper.writeValueAsString(Map.of("type", "LineString", "coordinates", coords));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize GeoJSON", e);
        }
    }

    public static double haversineMeters(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * EARTH_RADIUS_M * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
