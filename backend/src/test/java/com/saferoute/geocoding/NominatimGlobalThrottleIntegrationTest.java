package com.saferoute.geocoding;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.geocoding.dto.GeocodingPlaceDto;
import com.saferoute.geocoding.service.NominatimGeocodingService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
class NominatimGlobalThrottleIntegrationTest {

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    private HttpServer server;
    private LettuceConnectionFactory connectionFactory;
    private StringRedisTemplate redisTemplate;
    private final AtomicInteger upstreamCalls = new AtomicInteger(0);
    private final List<Long> upstreamTimestampsMs = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void setUp() throws Exception {
        upstreamCalls.set(0);
        upstreamTimestampsMs.clear();
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/", exchange -> {
            upstreamCalls.incrementAndGet();
            upstreamTimestampsMs.add(System.currentTimeMillis());
            String body = """
                    [{ "lat": "12.9716", "lon": "77.5946", "name": "Place", "display_name": "Place, Bengaluru", "address": { "city": "Bengaluru", "country_code": "in" } }]
                    """;
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();

        connectionFactory = new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
        connectionFactory.afterPropertiesSet();
        redisTemplate = new StringRedisTemplate(connectionFactory);
        redisTemplate.delete(NominatimGeocodingService.REDIS_THROTTLE_KEY);
    }

    @AfterEach
    void tearDown() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void enforces1050msMinimumIntervalAcrossMultipleInstancesAndBypassesThrottleOnCacheHits() throws Exception {
        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        NominatimGeocodingService instanceA = new NominatimGeocodingService(
                baseUrl, 5000, "Womens-SafeRoute-A/0.1", "in", 1050L, new ObjectMapper(), redisTemplate);
        NominatimGeocodingService instanceB = new NominatimGeocodingService(
                baseUrl, 5000, "Womens-SafeRoute-B/0.1", "in", 1050L, new ObjectMapper(), redisTemplate);

        long startMs = System.currentTimeMillis();
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            List<Callable<List<GeocodingPlaceDto>>> tasks = List.of(
                    () -> instanceA.search("Instance A Query 1", 5),
                    () -> instanceB.search("Instance B Query 1", 5),
                    () -> instanceA.search("Instance A Query 2", 5)
            );
            List<Future<List<GeocodingPlaceDto>>> futures = pool.invokeAll(tasks);
            for (Future<List<GeocodingPlaceDto>> f : futures) {
                assertEquals(1, f.get().size());
            }
        } finally {
            pool.shutdownNow();
        }
        long elapsedMs = System.currentTimeMillis() - startMs;
        assertEquals(3, upstreamCalls.get());
        assertTrue(elapsedMs >= 2000L, "Expected >=2000ms for 3 calls at 1050ms interval, got " + elapsedMs);

        List<Long> sorted = new ArrayList<>(upstreamTimestampsMs);
        Collections.sort(sorted);
        for (int i = 1; i < sorted.size(); i++) {
            long delta = sorted.get(i) - sorted.get(i - 1);
            assertTrue(delta >= 980L, "Expected >= ~1050ms spacing between upstream calls, got " + delta);
        }

        // Subsequent cache hit on instanceA must not hit upstream or wait for throttle
        long cacheStart = System.currentTimeMillis();
        assertEquals(1, instanceA.search("instance a query 1", 5).size());
        long cacheElapsed = System.currentTimeMillis() - cacheStart;
        assertEquals(3, upstreamCalls.get());
        assertTrue(cacheElapsed < 200L, "Cache hit should be immediate; took " + cacheElapsed);
    }
}
