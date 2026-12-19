package com.saferoute.routing.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.common.exception.ServiceUnavailableException;
import com.saferoute.routing.dto.GeoPoint;
import com.saferoute.routing.dto.RouteCalculationRequest;
import com.saferoute.routing.dto.RouteCandidate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Self-hosted GraphHopper routing adapter backed by OpenStreetMap data.
 * Never silently falls back to mock routes.
 */
@Component
public class GraphHopperRoutingAdapter implements RoutingProvider {

    private static final Logger log = LoggerFactory.getLogger(GraphHopperRoutingAdapter.class);
    private static final Set<String> SUPPORTED_PROFILES = Set.of("foot", "car");

    private final String baseUrl;
    private final long timeoutMs;
    private final String defaultProfile;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public GraphHopperRoutingAdapter(
            @Value("${saferoute.routing.graphhopper.base-url:http://localhost:8989}") String baseUrl,
            @Value("${saferoute.routing.graphhopper.timeout-ms:5000}") long timeoutMs,
            @Value("${saferoute.routing.graphhopper.profile:foot}") String defaultProfile,
            ObjectMapper objectMapper) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.timeoutMs = timeoutMs;
        this.defaultProfile = defaultProfile;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(timeoutMs))
                .build();
    }

    @Override
    public String providerName() {
        return "graphhopper";
    }

    @Override
    public List<RouteCandidate> calculateRoutes(RouteCalculationRequest request) {
        if (!Double.isFinite(request.originLat()) || !Double.isFinite(request.originLng())
                || !Double.isFinite(request.destinationLat()) || !Double.isFinite(request.destinationLng())) {
            throw new IllegalArgumentException("Route coordinates must be finite numbers");
        }
        if (Double.compare(request.originLat(), request.destinationLat()) == 0
                && Double.compare(request.originLng(), request.destinationLng()) == 0) {
            throw new IllegalArgumentException("Origin and destination coordinates must differ");
        }
        String profile = (request.profile() == null || request.profile().isBlank())
                ? defaultProfile : request.profile().trim().toLowerCase(Locale.ROOT);
        if (!SUPPORTED_PROFILES.contains(profile)) {
            throw new IllegalArgumentException("Unsupported routing profile: " + profile + " (supported: foot, car)");
        }
        int maxAlts = (request.maxAlternatives() != null && request.maxAlternatives() > 0)
                ? Math.min(3, request.maxAlternatives()) : 3;

        String url = maxAlts == 1
                ? String.format(Locale.ROOT,
                "%s/route?point=%.6f,%.6f&point=%.6f,%.6f&profile=%s&points_encoded=false",
                baseUrl,
                request.originLat(), request.originLng(),
                request.destinationLat(), request.destinationLng(),
                profile)
                : String.format(Locale.ROOT,
                "%s/route?point=%.6f,%.6f&point=%.6f,%.6f&profile=%s&points_encoded=false&algorithm=alternative_route&alternative_route.max_paths=%d",
                baseUrl,
                request.originLat(), request.originLng(),
                request.destinationLat(), request.destinationLng(),
                profile, maxAlts);

        try {
            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("GraphHopper returned HTTP {}", response.statusCode());
                throw new ServiceUnavailableException("Routing engine returned error status " + response.statusCode());
            }

            List<RouteCandidate> candidates = parseResponse(response.body(), profile);
            return candidates.size() > maxAlts ? candidates.subList(0, maxAlts) : candidates;
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("GraphHopper request failed: {}", ex.getMessage());
            throw new ServiceUnavailableException("Self-hosted routing engine is currently unavailable");
        }
    }

    public List<RouteCandidate> parseResponse(String jsonBody, String profile) {
        try {
            JsonNode root = objectMapper.readTree(jsonBody);
            JsonNode paths = root.path("paths");
            if (!paths.isArray() || paths.isEmpty()) {
                throw new ServiceUnavailableException("No routes returned by GraphHopper");
            }

            List<RouteCandidate> candidates = new ArrayList<>();
            for (JsonNode path : paths) {
                double distance = path.path("distance").asDouble(-1);
                double timeMs = path.path("time").asDouble(-1);
                JsonNode pointsNode = path.path("points");
                JsonNode coords = pointsNode.path("coordinates");
                if (distance <= 0 || timeMs <= 0 || !coords.isArray() || coords.size() < 2) {
                    continue;
                }
                List<GeoPoint> geoPoints = new ArrayList<>(coords.size());
                for (JsonNode c : coords) {
                    if (c.isArray() && c.size() >= 2) {
                        geoPoints.add(new GeoPoint(c.get(1).asDouble(), c.get(0).asDouble()));
                    }
                }
                if (geoPoints.size() < 2) {
                    continue;
                }
                String geoJson = objectMapper.writeValueAsString(pointsNode);
                candidates.add(new RouteCandidate(
                        providerName(),
                        profile,
                        distance,
                        timeMs / 1000.0,
                        geoJson,
                        geoPoints
                ));
            }
            if (candidates.isEmpty()) {
                throw new ServiceUnavailableException("No valid route candidates returned by GraphHopper");
            }
            return candidates;
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ServiceUnavailableException("Failed to parse routing engine response");
        }
    }

    @Override
    public boolean isHealthy() {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/health"))
                    .timeout(Duration.ofMillis(Math.min(timeoutMs, 2000)))
                    .GET()
                    .build();
            HttpResponse<Void> resp = httpClient.send(req, HttpResponse.BodyHandlers.discarding());
            return resp.statusCode() >= 200 && resp.statusCode() < 300;
        } catch (Exception ex) {
            return false;
        }
    }
}
