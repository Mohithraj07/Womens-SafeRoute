package com.saferoute.safety.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.common.exception.ResourceNotFoundException;
import com.saferoute.common.exception.ServiceUnavailableException;
import com.saferoute.safety.dto.CreateObservationRequest;
import com.saferoute.safety.dto.ReviewObservationRequest;
import com.saferoute.safety.dto.SafetyObservationDto;
import com.saferoute.safety.entity.SafetyFactorObservation;
import com.saferoute.safety.entity.VerificationStatus;
import com.saferoute.safety.repository.SafetyFactorObservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class SafetyObservationService {

    private static final Logger log = LoggerFactory.getLogger(SafetyObservationService.class);
    public static final int DEFAULT_TTL_DAYS = 30;
    public static final int MAX_TTL_DAYS = 180;
    public static final double MAX_OVERPASS_BBOX_DEGREES = 0.05;
    private static final double BBOX_EPSILON = 1e-6;
    private static final Duration OVERPASS_TIMEOUT = Duration.ofSeconds(15);
    private static final String DEFAULT_USER_AGENT = "Womens-SafeRoute/0.1.0 (personal-safety-app)";

    private final SafetyFactorObservationRepository repository;
    private final ObjectMapper objectMapper;
    private final List<String> overpassEndpoints;
    private final String overpassUserAgent;
    private final long overpassMinIntervalMs;
    private final long overpassCooldownMs;
    private final HttpClient httpClient;
    private final Map<String, Instant> endpointCooldownUntil = new ConcurrentHashMap<>();
    private final Object overpassRateLock = new Object();
    private long lastOverpassRequestMs = 0L;

    @Autowired
    public SafetyObservationService(
            SafetyFactorObservationRepository repository,
            ObjectMapper objectMapper,
            @Value("${saferoute.safety.overpass-urls:https://overpass.private.coffee/api/interpreter,https://overpass-api.de/api/interpreter,https://overpass.kumi.systems/api/interpreter}") String overpassUrls,
            @Value("${saferoute.safety.overpass-user-agent:" + DEFAULT_USER_AGENT + "}") String overpassUserAgent,
            @Value("${saferoute.safety.overpass-min-interval-ms:2000}") long overpassMinIntervalMs,
            @Value("${saferoute.safety.overpass-cooldown-ms:60000}") long overpassCooldownMs) {
        this(
                repository,
                objectMapper,
                parseEndpoints(overpassUrls),
                overpassUserAgent,
                overpassMinIntervalMs,
                overpassCooldownMs,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build()
        );
    }

    public SafetyObservationService(
            SafetyFactorObservationRepository repository,
            ObjectMapper objectMapper,
            String overpassUrl,
            HttpClient httpClient) {
        this(
                repository,
                objectMapper,
                parseEndpoints(overpassUrl),
                DEFAULT_USER_AGENT,
                0L,
                60_000L,
                httpClient
        );
    }

    public SafetyObservationService(
            SafetyFactorObservationRepository repository,
            ObjectMapper objectMapper,
            List<String> overpassEndpoints,
            String overpassUserAgent,
            long overpassMinIntervalMs,
            long overpassCooldownMs,
            HttpClient httpClient) {
        if (overpassEndpoints == null || overpassEndpoints.isEmpty()) {
            throw new IllegalArgumentException("At least one Overpass endpoint is required");
        }
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.overpassEndpoints = List.copyOf(overpassEndpoints);
        this.overpassUserAgent = (overpassUserAgent == null || overpassUserAgent.isBlank())
                ? DEFAULT_USER_AGENT : overpassUserAgent.trim();
        this.overpassMinIntervalMs = Math.max(0L, overpassMinIntervalMs);
        this.overpassCooldownMs = Math.max(1_000L, overpassCooldownMs);
        this.httpClient = httpClient;
    }

    private static List<String> parseEndpoints(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of("https://overpass.private.coffee/api/interpreter");
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .toList();
    }

    @Transactional
    public SafetyObservationDto submitObservation(UUID userId, CreateObservationRequest req) {
        if (userId == null) {
            throw new IllegalArgumentException("Authenticated user ID is required");
        }
        if (req == null) {
            throw new IllegalArgumentException("Observation request is required");
        }
        validateWgs84(req.latitude(), req.longitude());
        validateScore("lightingScore", req.lightingScore());
        validateScore("cctvScore", req.cctvScore());
        validateScore("publicActivityScore", req.publicActivityScore());
        validateNonNegative("policeDistanceMeters", req.policeDistanceMeters());
        validateNonNegative("hospitalDistanceMeters", req.hospitalDistanceMeters());

        int ttlDays = req.ttlDays() != null ? req.ttlDays() : DEFAULT_TTL_DAYS;
        if (ttlDays < 1 || ttlDays > MAX_TTL_DAYS) {
            throw new IllegalArgumentException("ttlDays must be between 1 and " + MAX_TTL_DAYS);
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        SafetyFactorObservation obs = new SafetyFactorObservation();
        obs.setSegmentGeohash(toSegmentGeohash(req.latitude(), req.longitude()));
        obs.setAreaName(req.areaName());
        obs.setLightingScore(req.lightingScore());
        obs.setCctvScore(req.cctvScore());
        obs.setPoliceVerified(req.policeVerified());
        obs.setPoliceOperational24x7(req.policeOperational24x7());
        obs.setPolicePublicAccessible(req.policePublicAccessible());
        obs.setPoliceDistanceMeters(req.policeDistanceMeters());
        obs.setHospitalVerified(req.hospitalVerified());
        obs.setHospitalOperational24x7(req.hospitalOperational24x7());
        obs.setHospitalPublicAccessible(req.hospitalPublicAccessible());
        obs.setHospitalDistanceMeters(req.hospitalDistanceMeters());
        obs.setPublicActivityScore(req.publicActivityScore());
        obs.setSeriousHazard(req.seriousHazard());
        obs.setHazardDescription(req.hazardDescription());
        obs.setObservedAt(now);
        obs.setExpiresAt(now.plusDays(ttlDays));
        obs.setSourceType("COMMUNITY_SUBMISSION");
        obs.setProvenance("COMMUNITY_SUBMISSION");
        // Community submissions must NEVER be auto-approved
        obs.setVerificationStatus(VerificationStatus.PENDING);
        obs.setEvidenceNote(req.evidenceNote());
        obs.setEvidenceUrl(req.evidenceUrl());
        obs.setSubmittedByUserId(userId);

        SafetyFactorObservation saved = repository.save(obs);
        return SafetyObservationDto.fromEntity(saved);
    }

    @Transactional
    public SafetyObservationDto reviewObservation(UUID adminUserId, UUID observationId, ReviewObservationRequest req) {
        if (adminUserId == null) {
            throw new IllegalArgumentException("Reviewer user ID is required");
        }
        if (observationId == null) {
            throw new IllegalArgumentException("Observation ID is required");
        }
        if (req == null || req.decision() == null) {
            throw new IllegalArgumentException("Review decision is required");
        }
        if (req.decision() == VerificationStatus.PENDING) {
            throw new IllegalArgumentException("Review decision must be APPROVED or REJECTED");
        }

        SafetyFactorObservation obs = repository.findById(observationId)
                .orElseThrow(() -> new ResourceNotFoundException("Safety observation not found: " + observationId));

        obs.setVerificationStatus(req.decision());
        obs.setReviewedByUserId(adminUserId);
        obs.setReviewedAt(OffsetDateTime.now(ZoneOffset.UTC));
        obs.setReviewNote(req.reviewNote());

        SafetyFactorObservation saved = repository.save(obs);
        return SafetyObservationDto.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public List<SafetyObservationDto> getMyObservations(UUID userId) {
        if (userId == null) {
            throw new IllegalArgumentException("Authenticated user ID is required");
        }
        return repository.findBySubmittedByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(SafetyObservationDto::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<SafetyObservationDto> getApprovedAreaObservations(double lat, double lng) {
        validateWgs84(lat, lng);
        List<String> keys = new ArrayList<>(9);
        for (int dLat = -1; dLat <= 1; dLat++) {
            for (int dLng = -1; dLng <= 1; dLng++) {
                double nLat = Math.max(-90.0, Math.min(90.0, lat + (dLat * 0.001)));
                double nLng = Math.max(-180.0, Math.min(180.0, lng + (dLng * 0.001)));
                String key = toSegmentGeohash(nLat, nLng);
                if (!keys.contains(key)) {
                    keys.add(key);
                }
            }
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return repository
                .findBySegmentGeohashInAndVerificationStatusAndExpiresAtAfter(keys, VerificationStatus.APPROVED, now)
                .stream()
                .map(SafetyObservationDto::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<SafetyObservationDto> getPendingObservations() {
        return repository.findByVerificationStatusOrderByCreatedAtDesc(VerificationStatus.PENDING).stream()
                .map(SafetyObservationDto::fromEntity)
                .toList();
    }

    @Transactional
    public List<SafetyObservationDto> ingestFromOsmOverpass(
            UUID adminUserId,
            double south,
            double west,
            double north,
            double east) {
        if (adminUserId == null) {
            throw new IllegalArgumentException("Admin user ID is required");
        }
        validateWgs84(south, west);
        validateWgs84(north, east);
        if (south >= north || west >= east) {
            throw new IllegalArgumentException("Invalid bounding box: south < north and west < east required");
        }
        if ((north - south) > MAX_OVERPASS_BBOX_DEGREES + BBOX_EPSILON
                || (east - west) > MAX_OVERPASS_BBOX_DEGREES + BBOX_EPSILON) {
            throw new IllegalArgumentException(
                    "Bounding box exceeds maximum " + MAX_OVERPASS_BBOX_DEGREES + " degree limit");
        }

        String query = String.format(
                Locale.ROOT,
                "[out:json][timeout:15];(" +
                        "node[\"highway\"=\"street_lamp\"](%.6f,%.6f,%.6f,%.6f);" +
                        "nwr[\"amenity\"=\"police\"](%.6f,%.6f,%.6f,%.6f);" +
                        "nwr[\"amenity\"=\"hospital\"](%.6f,%.6f,%.6f,%.6f);" +
                        "nwr[\"man_made\"=\"surveillance\"](%.6f,%.6f,%.6f,%.6f);" +
                        ");out center;",
                south, west, north, east,
                south, west, north, east,
                south, west, north, east,
                south, west, north, east
        );

        String formBody = "data=" + URLEncoder.encode(query, StandardCharsets.UTF_8);
        String responseBody = executeOverpassWithFailover(formBody);

        double centerLat = (south + north) / 2.0;
        double centerLng = (west + east) / 2.0;
        List<SafetyFactorObservation> parsed = parseOverpassJson(responseBody, centerLat, centerLng);
        if (parsed.isEmpty()) {
            return List.of();
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<String> geohashes = parsed.stream()
                .map(SafetyFactorObservation::getSegmentGeohash)
                .distinct()
                .toList();
        Set<String> existingActiveGeohashes = new HashSet<>();
        for (SafetyFactorObservation existing : repository.findBySegmentGeohashInAndProvenanceAndExpiresAtAfter(
                geohashes, "OSM_OVERPASS", now)) {
            existingActiveGeohashes.add(existing.getSegmentGeohash());
        }

        List<SafetyFactorObservation> toInsert = new ArrayList<>();
        for (SafetyFactorObservation obs : parsed) {
            if (!existingActiveGeohashes.contains(obs.getSegmentGeohash())) {
                obs.setSubmittedByUserId(adminUserId);
                toInsert.add(obs);
            }
        }
        if (toInsert.isEmpty()) {
            return List.of();
        }
        List<SafetyFactorObservation> saved = repository.saveAll(toInsert);
        return saved.stream().map(SafetyObservationDto::fromEntity).toList();
    }

    private String executeOverpassWithFailover(String formBody) {
        Instant now = Instant.now();
        List<String> eligible = overpassEndpoints.stream()
                .filter(ep -> {
                    Instant until = endpointCooldownUntil.get(ep);
                    return until == null || !until.isAfter(now);
                })
                .toList();
        if (eligible.isEmpty()) {
            throw new ServiceUnavailableException(
                    "All Overpass endpoints are in temporary cooldown; try again later");
        }

        String lastError = "Overpass API unavailable";
        for (String endpoint : eligible) {
            String host = safeHost(endpoint);
            throttleOverpassRequests();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .timeout(OVERPASS_TIMEOUT)
                    .header("User-Agent", overpassUserAgent)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(formBody))
                    .build();

            try {
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                if (status >= 200 && status < 300) {
                    String body = response.body();
                    if (body != null && body.stripLeading().startsWith("{")) {
                        endpointCooldownUntil.remove(endpoint);
                        return body;
                    }
                    endpointCooldownUntil.put(endpoint, Instant.now().plusMillis(overpassCooldownMs));
                    log.warn("Overpass endpoint host={} returned non-JSON HTTP {}; cooling down for {}ms",
                            host, status, overpassCooldownMs);
                    lastError = "Overpass API returned non-JSON response";
                    continue;
                }
                if (status == 429 || status == 502 || status == 503 || status == 504) {
                    long cooldown = parseRetryAfterMs(response);
                    endpointCooldownUntil.put(endpoint, Instant.now().plusMillis(cooldown));
                    log.warn("Overpass endpoint host={} returned HTTP {}; cooling down for {}ms", host, status, cooldown);
                    lastError = "Overpass API returned HTTP " + status;
                    continue;
                }
                log.warn("Overpass endpoint host={} returned non-retryable HTTP {}", host, status);
                lastError = "Overpass API returned HTTP " + status;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ServiceUnavailableException("Overpass API request interrupted");
            } catch (IOException e) {
                endpointCooldownUntil.put(endpoint, Instant.now().plusMillis(overpassCooldownMs));
                log.warn("Overpass endpoint host={} failed ({}); cooling down for {}ms",
                        host, e.getClass().getSimpleName(), overpassCooldownMs);
                lastError = "Overpass API request failed (" + e.getClass().getSimpleName() + ")";
            }
        }
        throw new ServiceUnavailableException(lastError);
    }

    private void throttleOverpassRequests() {
        if (overpassMinIntervalMs <= 0L) {
            return;
        }
        synchronized (overpassRateLock) {
            long nowMs = System.currentTimeMillis();
            long waitMs = (lastOverpassRequestMs + overpassMinIntervalMs) - nowMs;
            if (waitMs > 0L) {
                try {
                    Thread.sleep(waitMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new ServiceUnavailableException("Overpass API request interrupted");
                }
            }
            lastOverpassRequestMs = System.currentTimeMillis();
        }
    }

    private long parseRetryAfterMs(HttpResponse<?> response) {
        String retryAfter = response.headers().firstValue("Retry-After").orElse(null);
        if (retryAfter != null && !retryAfter.isBlank()) {
            try {
                long seconds = Long.parseLong(retryAfter.trim());
                return Math.min(300_000L, Math.max(5_000L, seconds * 1_000L));
            } catch (NumberFormatException ignored) {
            }
        }
        return overpassCooldownMs;
    }

    private static String safeHost(String url) {
        try {
            String host = URI.create(url).getHost();
            return host != null ? host : "unknown-host";
        } catch (Exception ex) {
            return "unknown-host";
        }
    }

    public List<SafetyFactorObservation> parseOverpassJson(String json, double centerLat, double centerLng) {
        if (json == null || json.isBlank()) {
            throw new ServiceUnavailableException("Overpass API returned empty response");
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(json);
        } catch (IOException e) {
            throw new ServiceUnavailableException("Failed to parse Overpass API JSON response");
        }

        JsonNode elements = root.path("elements");
        if (!elements.isArray() || elements.isEmpty()) {
            return List.of();
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Map<String, CellAccumulator> cells = new LinkedHashMap<>();

        for (JsonNode el : elements) {
            JsonNode tags = el.path("tags");
            if (!tags.isObject()) {
                continue;
            }
            double lat = extractCoord(el, "lat", centerLat);
            double lng = extractCoord(el, "lon", centerLng);
            String geohash = toSegmentGeohash(lat, lng);
            CellAccumulator acc = cells.computeIfAbsent(geohash, k -> new CellAccumulator(geohash));

            String highway = tags.path("highway").asText("");
            String amenity = tags.path("amenity").asText("");
            String manMade = tags.path("man_made").asText("");
            String name = tags.path("name").asText("");
            String openingHours = tags.path("opening_hours").asText("");
            String access = tags.path("access").asText("");

            if (acc.areaName == null && !name.isBlank()) {
                acc.areaName = truncate(name, 150);
            }
            if ("street_lamp".equals(highway)) {
                acc.streetLampCount++;
            }
            if ("surveillance".equals(manMade)) {
                acc.cctvCount++;
            }
            if ("police".equals(amenity)) {
                acc.policeVerified = true;
                acc.police24x7 = acc.police24x7 || "24/7".equalsIgnoreCase(openingHours.trim());
                acc.policePublicAccessible = acc.policePublicAccessible || isPublicAccess(access);
                double dist = haversineMeters(lat, lng, centerLat, centerLng);
                acc.policeDistanceMeters = acc.policeDistanceMeters == null
                        ? dist : Math.min(acc.policeDistanceMeters, dist);
            }
            if ("hospital".equals(amenity)) {
                acc.hospitalVerified = true;
                acc.hospital24x7 = acc.hospital24x7 || "24/7".equalsIgnoreCase(openingHours.trim());
                acc.hospitalPublicAccessible = acc.hospitalPublicAccessible || isPublicAccess(access);
                double dist = haversineMeters(lat, lng, centerLat, centerLng);
                acc.hospitalDistanceMeters = acc.hospitalDistanceMeters == null
                        ? dist : Math.min(acc.hospitalDistanceMeters, dist);
            }
            acc.elementCount++;
        }

        List<SafetyFactorObservation> observations = new ArrayList<>(cells.size());
        for (CellAccumulator acc : cells.values()) {
            if (acc.elementCount == 0) {
                continue;
            }
            SafetyFactorObservation obs = new SafetyFactorObservation();
            obs.setSegmentGeohash(acc.geohash);
            obs.setAreaName(acc.areaName);
            if (acc.streetLampCount > 0) {
                obs.setLightingScore(Math.min(100.0, acc.streetLampCount * 25.0));
            }
            if (acc.cctvCount > 0) {
                obs.setCctvScore(Math.min(100.0, acc.cctvCount * 35.0));
            }
            obs.setPoliceVerified(acc.policeVerified);
            obs.setPoliceOperational24x7(acc.police24x7);
            obs.setPolicePublicAccessible(acc.policePublicAccessible);
            obs.setPoliceDistanceMeters(acc.policeDistanceMeters);
            obs.setHospitalVerified(acc.hospitalVerified);
            obs.setHospitalOperational24x7(acc.hospital24x7);
            obs.setHospitalPublicAccessible(acc.hospitalPublicAccessible);
            obs.setHospitalDistanceMeters(acc.hospitalDistanceMeters);
            obs.setObservedAt(now);
            obs.setExpiresAt(now.plusDays(DEFAULT_TTL_DAYS));
            obs.setSourceType("OSM_OVERPASS");
            obs.setProvenance("OSM_OVERPASS");
            obs.setVerificationStatus(VerificationStatus.PENDING);
            obs.setEvidenceNote("Ingested from OSM Overpass (" + acc.elementCount + " elements)");
            observations.add(obs);
        }
        return observations;
    }

    public static String toSegmentGeohash(double lat, double lng) {
        return String.format(Locale.ROOT, "%.3f,%.3f", lat, lng);
    }

    private static double extractCoord(JsonNode el, String field, double fallback) {
        if (el.has(field) && el.get(field).isNumber()) {
            return el.get(field).asDouble();
        }
        JsonNode center = el.path("center");
        if (center.has(field) && center.get(field).isNumber()) {
            return center.get(field).asDouble();
        }
        return fallback;
    }

    private static boolean isPublicAccess(String access) {
        if (access == null || access.isBlank()) {
            return true;
        }
        String trimmed = access.trim().toLowerCase(Locale.ROOT);
        return !"private".equals(trimmed) && !"no".equals(trimmed);
    }

    private static double haversineMeters(double lat1, double lng1, double lat2, double lng2) {
        double r = 6_371_000.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return r * 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));
    }

    private static void validateWgs84(Double lat, Double lng) {
        if (lat == null || lng == null || !Double.isFinite(lat) || !Double.isFinite(lng)) {
            throw new IllegalArgumentException("Latitude and longitude must be finite numbers");
        }
        if (lat < -90.0 || lat > 90.0 || lng < -180.0 || lng > 180.0) {
            throw new IllegalArgumentException("Coordinates out of WGS84 range");
        }
    }

    private static void validateScore(String name, Double score) {
        if (score != null && (!Double.isFinite(score) || score < 0.0 || score > 100.0)) {
            throw new IllegalArgumentException(name + " must be between 0.0 and 100.0");
        }
    }

    private static void validateNonNegative(String name, Double value) {
        if (value != null && (!Double.isFinite(value) || value < 0.0)) {
            throw new IllegalArgumentException(name + " must be non-negative");
        }
    }

    private static String truncate(String val, int maxLen) {
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }

    private static final class CellAccumulator {
        final String geohash;
        String areaName;
        int streetLampCount;
        int cctvCount;
        boolean policeVerified;
        boolean police24x7;
        boolean policePublicAccessible;
        Double policeDistanceMeters;
        boolean hospitalVerified;
        boolean hospital24x7;
        boolean hospitalPublicAccessible;
        Double hospitalDistanceMeters;
        int elementCount;

        CellAccumulator(String geohash) {
            this.geohash = geohash;
        }
    }
}
