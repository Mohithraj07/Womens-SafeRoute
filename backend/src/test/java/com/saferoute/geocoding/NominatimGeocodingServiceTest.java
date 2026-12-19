package com.saferoute.geocoding;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.common.exception.ServiceUnavailableException;
import com.saferoute.geocoding.dto.GeocodingPlaceDto;
import com.saferoute.geocoding.service.NominatimGeocodingService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class NominatimGeocodingServiceTest {

    private HttpServer server;
    private NominatimGeocodingService service;
    private final AtomicInteger requestCount = new AtomicInteger(0);
    private final AtomicReference<String> lastUserAgent = new AtomicReference<>();
    private volatile int mockStatus = 200;
    private volatile String mockBody = "[]";

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/", exchange -> {
            requestCount.incrementAndGet();
            lastUserAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
            byte[] bytes = mockBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(mockStatus, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        service = new NominatimGeocodingService(
                baseUrl,
                3000,
                "Womens-SafeRoute-Test/0.1",
                "in",
                0L,
                new ObjectMapper()
        );
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void searchParsesResultsSendsUserAgentAndCachesRepeatCalls() {
        mockBody = """
                [
                  {
                    "lat": "12.9766",
                    "lon": "77.5713",
                    "name": "Majestic Bus Station",
                    "display_name": "Majestic Bus Station, Kempegowda, Bengaluru, Karnataka, India",
                    "category": "amenity",
                    "type": "bus_station",
                    "address": { "suburb": "Kempegowda", "city": "Bengaluru", "country_code": "in" }
                  }
                ]
                """;
        List<GeocodingPlaceDto> first = service.search("Majestic Bengaluru", 5);
        List<GeocodingPlaceDto> second = service.search("majestic bengaluru", 5);

        assertEquals(1, first.size());
        assertEquals("Majestic Bus Station, Kempegowda, Bengaluru", first.get(0).shortName());
        assertEquals(12.9766, first.get(0).latitude(), 0.0001);
        assertEquals(77.5713, first.get(0).longitude(), 0.0001);
        assertEquals(NominatimGeocodingService.ATTRIBUTION, first.get(0).attribution());
        assertEquals("Womens-SafeRoute-Test/0.1", lastUserAgent.get());
        assertEquals(1, requestCount.get());
        assertEquals(1, second.size());
    }

    @Test
    void reverseGeocodesValidCoordinates() {
        mockBody = """
                {
                  "lat": "12.9716",
                  "lon": "77.5946",
                  "name": "MG Road",
                  "display_name": "MG Road, Ashok Nagar, Bengaluru, Karnataka, India",
                  "category": "highway",
                  "type": "primary",
                  "address": { "suburb": "Ashok Nagar", "city": "Bengaluru", "country_code": "in" }
                }
                """;
        GeocodingPlaceDto place = service.reverse(12.9716, 77.5946);
        assertEquals("MG Road, Ashok Nagar, Bengaluru", place.shortName());
        assertTrue(place.attribution().contains("OpenStreetMap"));
    }

    @Test
    void rejectsInvalidInputsAndThrowsServiceUnavailableOnUpstreamFailure() {
        assertThrows(IllegalArgumentException.class, () -> service.search("a", 5));
        assertThrows(IllegalArgumentException.class, () -> service.reverse(95.0, 77.5));

        mockStatus = 503;
        mockBody = "{\"error\":\"busy\"}";
        assertThrows(ServiceUnavailableException.class, () -> service.search("Indiranagar", 5));
        assertThrows(IllegalArgumentException.class, () -> service.search("x".repeat(121), 5));
        assertThrows(IllegalArgumentException.class, () -> service.reverse(Double.NaN, 77.5));
        assertThrows(IllegalArgumentException.class, () -> service.reverse(12.9, 181.0));
    }

    @Test
    void ignoresOutOfRangeCoordinatesFromUpstreamAndDoesNotLeakQueryOnFailure() {
        mockBody = """
                [
                  { "lat": "95.0", "lon": "77.5", "display_name": "Invalid Place" },
                  { "lat": "12.9716", "lon": "77.5946", "name": "MG Road", "display_name": "MG Road, Bengaluru", "address": { "city": "Bengaluru", "country_code": "in" } }
                ]
                """;
        List<GeocodingPlaceDto> results = service.search("MG Road", 5);
        assertEquals(1, results.size());
        assertEquals("MG Road, Bengaluru", results.get(0).shortName());

        server.stop(0);
        ServiceUnavailableException ex = assertThrows(
                ServiceUnavailableException.class,
                () -> service.search("SecretSensitivePlaceName", 5));
        assertFalse(ex.getMessage().contains("SecretSensitivePlaceName"));
    }

    @Test
    void failsClosedWhenRedisIsNotConfiguredAndMinIntervalIsPositive() {
        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        NominatimGeocodingService noRedisService = new NominatimGeocodingService(
                baseUrl, 3000, "Womens-SafeRoute-Test/0.1", "in", 1050L, new ObjectMapper(), null);

        assertThrows(ServiceUnavailableException.class, () -> noRedisService.search("MG Road", 5));
        assertEquals(0, requestCount.get());
    }

    @Test
    void servesCachedResultsWhileRedisDownFailsClosedForUncachedAndRecoversWithRedis() {
        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        AtomicBoolean redisUp = new AtomicBoolean(true);
        when(redis.execute(any(RedisScript.class), anyList(), any(), any(), any())).thenAnswer(inv -> {
            if (!redisUp.get()) {
                throw new RuntimeException("Simulated Redis outage");
            }
            return 0L;
        });

        NominatimGeocodingService guarded = new NominatimGeocodingService(
                baseUrl, 3000, "Womens-SafeRoute-Test/0.1", "in", 1050L, new ObjectMapper(), redis);
        mockBody = """
                [{ "lat": "12.9716", "lon": "77.5946", "name": "MG Road", "display_name": "MG Road, Bengaluru", "address": { "city": "Bengaluru", "country_code": "in" } }]
                """;

        assertEquals(1, guarded.search("MG Road", 5).size());
        assertEquals(1, requestCount.get());

        // Simulate Redis outage: cached query still succeeds, uncached query fails closed without upstream call
        redisUp.set(false);
        assertEquals(1, guarded.search("mg road", 5).size());
        assertThrows(ServiceUnavailableException.class, () -> guarded.search("Indiranagar", 5));
        assertEquals(1, requestCount.get());

        // Recover Redis: uncached query succeeds
        redisUp.set(true);
        assertEquals(1, guarded.search("Indiranagar", 5).size());
        assertEquals(2, requestCount.get());
    }

    @Test
    void interruptedThrottleWaitFailsClosedWithoutCallingUpstream() {
        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(any(RedisScript.class), anyList(), any(), any(), any())).thenReturn(5000L);

        NominatimGeocodingService guarded = new NominatimGeocodingService(
                baseUrl, 3000, "Womens-SafeRoute-Test/0.1", "in", 1050L, new ObjectMapper(), redis);

        Thread.currentThread().interrupt();
        try {
            assertThrows(ServiceUnavailableException.class, () -> guarded.search("Koramangala", 5));
            assertEquals(0, requestCount.get());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void cacheHitsDoNotTriggerUpstreamRequestsOrConsumeThrottleWait() {
        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        NominatimGeocodingService throttledService = new NominatimGeocodingService(
                baseUrl, 3000, "Womens-SafeRoute-Test/0.1", "in", 0L, new ObjectMapper());
        mockBody = """
                [{ "lat": "12.9716", "lon": "77.5946", "name": "MG Road", "display_name": "MG Road, Bengaluru", "address": { "city": "Bengaluru", "country_code": "in" } }]
                """;

        assertEquals(1, throttledService.search("MG Road", 5).size());
        long startMs = System.currentTimeMillis();
        for (int i = 0; i < 10; i++) {
            assertEquals(1, throttledService.search("mg road", 5).size());
        }
        long elapsedMs = System.currentTimeMillis() - startMs;
        assertEquals(1, requestCount.get());
        assertTrue(elapsedMs < 200L, "Cache hits should not sleep for throttle; elapsed=" + elapsedMs);
    }
}
