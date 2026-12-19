package com.saferoute.geocoding.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.common.exception.ServiceUnavailableException;
import com.saferoute.geocoding.dto.GeocodingPlaceDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Backend proxy for OpenStreetMap Nominatim geocoding.
 * Enforces Nominatim's User-Agent, 1 req/s throttling, and short-term caching,
 * without logging precise user coordinates or search queries.
 */
@Service
public class NominatimGeocodingService {

    private static final Logger log = LoggerFactory.getLogger(NominatimGeocodingService.class);
    public static final String ATTRIBUTION = "© OpenStreetMap contributors (Nominatim)";
    public static final String REDIS_THROTTLE_KEY = "saferoute:nominatim:next_allowed_ms";
    private static final Duration CACHE_TTL = Duration.ofMinutes(15);
    private static final int MAX_CACHE_ENTRIES = 500;
    private static final DefaultRedisScript<Long> GLOBAL_THROTTLE_SCRIPT = new DefaultRedisScript<>(
            "local currentNext = tonumber(redis.call('GET', KEYS[1]) or '0') "
                    + "local nowMs = tonumber(ARGV[1]) "
                    + "local minIntervalMs = tonumber(ARGV[2]) "
                    + "local ttlMs = tonumber(ARGV[3]) "
                    + "local scheduled = nowMs "
                    + "if currentNext > nowMs then scheduled = currentNext end "
                    + "local newNext = scheduled + minIntervalMs "
                    + "redis.call('PSETEX', KEYS[1], ttlMs, tostring(newNext)) "
                    + "return scheduled - nowMs",
            Long.class
    );

    private record CacheEntry<T>(T value, Instant expiresAt) {}

    private final String baseUrl;
    private final long timeoutMs;
    private final String userAgent;
    private final String countryCodes;
    private final long minIntervalMs;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final StringRedisTemplate redisTemplate;

    private final Map<String, CacheEntry<List<GeocodingPlaceDto>>> searchCache = new ConcurrentHashMap<>();
    private final Map<String, CacheEntry<GeocodingPlaceDto>> reverseCache = new ConcurrentHashMap<>();

    public NominatimGeocodingService(
            String baseUrl,
            long timeoutMs,
            String userAgent,
            String countryCodes,
            long minIntervalMs,
            ObjectMapper objectMapper) {
        this(baseUrl, timeoutMs, userAgent, countryCodes, minIntervalMs, objectMapper, null);
    }

    @Autowired
    public NominatimGeocodingService(
            @Value("${saferoute.geocoding.nominatim.base-url:https://nominatim.openstreetmap.org}") String baseUrl,
            @Value("${saferoute.geocoding.nominatim.timeout-ms:5000}") long timeoutMs,
            @Value("${saferoute.geocoding.nominatim.user-agent:Womens-SafeRoute/0.1.0 (personal-safety-app)}") String userAgent,
            @Value("${saferoute.geocoding.nominatim.country-codes:in}") String countryCodes,
            @Value("${saferoute.geocoding.nominatim.min-interval-ms:1050}") long minIntervalMs,
            ObjectMapper objectMapper,
            @Autowired(required = false) StringRedisTemplate redisTemplate) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.timeoutMs = timeoutMs;
        this.userAgent = userAgent;
        this.countryCodes = countryCodes;
        this.minIntervalMs = Math.max(0L, minIntervalMs);
        this.objectMapper = objectMapper;
        this.redisTemplate = redisTemplate;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(timeoutMs))
                .build();
    }

    public List<GeocodingPlaceDto> search(String rawQuery, int requestedLimit) {
        if (rawQuery == null || rawQuery.trim().length() < 2) {
            throw new IllegalArgumentException("Search query must be at least 2 characters");
        }
        String query = rawQuery.trim();
        if (query.length() > 120) {
            throw new IllegalArgumentException("Search query must not exceed 120 characters");
        }
        int limit = Math.min(8, Math.max(1, requestedLimit));
        String cacheKey = query.toLowerCase(Locale.ROOT) + "|" + limit;
        Instant now = Instant.now();
        CacheEntry<List<GeocodingPlaceDto>> cached = searchCache.get(cacheKey);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.value();
        }

        String encodedQ = URLEncoder.encode(query, StandardCharsets.UTF_8);
        String ccParam = (countryCodes != null && !countryCodes.isBlank())
                ? "&countrycodes=" + URLEncoder.encode(countryCodes, StandardCharsets.UTF_8) : "";
        String url = String.format(Locale.ROOT,
                "%s/search?format=jsonv2&addressdetails=1&accept-language=en&limit=%d%s&q=%s",
                baseUrl, limit, ccParam, encodedQ);

        String body = executeUpstreamGet(url);
        try {
            JsonNode arr = objectMapper.readTree(body);
            if (!arr.isArray()) {
                throw new ServiceUnavailableException("Geocoding provider returned an unexpected response");
            }
            List<GeocodingPlaceDto> results = new ArrayList<>();
            for (JsonNode node : arr) {
                GeocodingPlaceDto place = mapPlace(node);
                if (place != null) {
                    results.add(place);
                }
            }
            evictIfNeeded(searchCache);
            searchCache.put(cacheKey, new CacheEntry<>(List.copyOf(results), now.plus(CACHE_TTL)));
            return results;
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Failed to parse geocoding search response: {}", ex.getClass().getSimpleName());
            throw new ServiceUnavailableException("Geocoding service is temporarily unavailable");
        }
    }

    public GeocodingPlaceDto reverse(double lat, double lng) {
        if (!Double.isFinite(lat) || lat < -90.0 || lat > 90.0
                || !Double.isFinite(lng) || lng < -180.0 || lng > 180.0) {
            throw new IllegalArgumentException("Valid latitude and longitude are required");
        }
        String cacheKey = String.format(Locale.ROOT, "%.4f,%.4f", lat, lng);
        Instant now = Instant.now();
        CacheEntry<GeocodingPlaceDto> cached = reverseCache.get(cacheKey);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.value();
        }

        String url = String.format(Locale.ROOT,
                "%s/reverse?format=jsonv2&addressdetails=1&accept-language=en&lat=%.6f&lon=%.6f",
                baseUrl, lat, lng);

        String body = executeUpstreamGet(url);
        try {
            JsonNode node = objectMapper.readTree(body);
            if (node.has("error")) {
                throw new ServiceUnavailableException("Location could not be reverse-geocoded");
            }
            GeocodingPlaceDto place = mapPlace(node);
            if (place == null) {
                throw new ServiceUnavailableException("Geocoding provider returned incomplete location data");
            }
            evictIfNeeded(reverseCache);
            reverseCache.put(cacheKey, new CacheEntry<>(place, now.plus(CACHE_TTL)));
            return place;
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Failed to parse reverse geocoding response: {}", ex.getClass().getSimpleName());
            throw new ServiceUnavailableException("Geocoding service is temporarily unavailable");
        }
    }

    private String executeUpstreamGet(String url) {
        throttleUpstream();
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", userAgent)
                    .header("Accept", "application/json")
                    .timeout(Duration.ofMillis(timeoutMs))
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("Geocoding provider returned HTTP {}", response.statusCode());
                throw new ServiceUnavailableException("Geocoding service is temporarily unavailable");
            }
            return response.body();
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Geocoding provider request failed: {}", ex.getClass().getSimpleName());
            throw new ServiceUnavailableException("Geocoding service is temporarily unavailable");
        }
    }

    private void throttleUpstream() {
        if (minIntervalMs <= 0L) {
            return;
        }
        if (redisTemplate == null) {
            log.warn("Redis global geocoding throttle is not configured; failing closed");
            throw new ServiceUnavailableException("Geocoding service is temporarily unavailable");
        }
        Long waitMs;
        try {
            long nowMs = System.currentTimeMillis();
            long ttlMs = Math.max(60_000L, minIntervalMs * 10L);
            waitMs = redisTemplate.execute(
                    GLOBAL_THROTTLE_SCRIPT,
                    List.of(REDIS_THROTTLE_KEY),
                    String.valueOf(nowMs),
                    String.valueOf(minIntervalMs),
                    String.valueOf(ttlMs)
            );
        } catch (Exception ex) {
            log.warn("Redis global geocoding throttle unavailable ({}); failing closed",
                    ex.getClass().getSimpleName());
            throw new ServiceUnavailableException("Geocoding service is temporarily unavailable");
        }
        if (waitMs == null) {
            log.warn("Redis global geocoding throttle returned null; failing closed");
            throw new ServiceUnavailableException("Geocoding service is temporarily unavailable");
        }
        if (waitMs > 0L) {
            sleepQuietly(waitMs);
        }
    }

    private static void sleepQuietly(long waitMs) {
        try {
            Thread.sleep(waitMs);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("Geocoding service request interrupted");
        }
    }

    private GeocodingPlaceDto mapPlace(JsonNode node) {
        String latStr = node.path("lat").asText("");
        String lonStr = node.path("lon").asText("");
        if (latStr.isEmpty() || lonStr.isEmpty()) {
            return null;
        }
        double lat;
        double lng;
        try {
            lat = Double.parseDouble(latStr);
            lng = Double.parseDouble(lonStr);
        } catch (NumberFormatException ex) {
            return null;
        }
        if (!Double.isFinite(lat) || lat < -90.0 || lat > 90.0
                || !Double.isFinite(lng) || lng < -180.0 || lng > 180.0) {
            return null;
        }
        String displayName = node.path("display_name").asText("");
        String shortName = buildShortName(node, displayName);
        String category = node.path("category").asText("");
        String type = node.path("type").asText("");
        String countryCode = node.path("address").path("country_code").asText("");
        return new GeocodingPlaceDto(displayName, shortName, lat, lng, category, type, countryCode, ATTRIBUTION);
    }

    private String buildShortName(JsonNode node, String displayName) {
        String name = node.path("name").asText("").trim();
        JsonNode addr = node.path("address");
        String area = firstNonBlank(
                addr.path("suburb").asText(""),
                addr.path("neighbourhood").asText(""),
                addr.path("road").asText("")
        );
        String city = firstNonBlank(
                addr.path("city").asText(""),
                addr.path("town").asText(""),
                addr.path("village").asText(""),
                addr.path("state_district").asText("")
        );
        List<String> parts = new ArrayList<>();
        if (!name.isEmpty()) parts.add(name);
        if (!area.isEmpty() && !area.equalsIgnoreCase(name)) parts.add(area);
        if (!city.isEmpty() && !city.equalsIgnoreCase(name) && !city.equalsIgnoreCase(area)) parts.add(city);
        if (!parts.isEmpty()) {
            return String.join(", ", parts);
        }
        if (!displayName.isEmpty()) {
            int comma = displayName.indexOf(',');
            if (comma > 0) {
                int second = displayName.indexOf(',', comma + 1);
                return second > 0 ? displayName.substring(0, second).trim() : displayName;
            }
            return displayName;
        }
        return "Selected location";
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return "";
    }

    private static <T> void evictIfNeeded(Map<String, T> cache) {
        if (cache.size() >= MAX_CACHE_ENTRIES) {
            cache.clear();
        }
    }
}
