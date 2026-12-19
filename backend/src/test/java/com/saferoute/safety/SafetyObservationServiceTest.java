package com.saferoute.safety;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.common.exception.ResourceNotFoundException;
import com.saferoute.common.exception.ServiceUnavailableException;
import com.saferoute.routing.dto.GeoPoint;
import com.saferoute.routing.dto.RouteCalculationRequest;
import com.saferoute.routing.dto.RouteCandidate;
import com.saferoute.routing.service.DevMockRoutingAdapter;
import com.saferoute.routing.service.GraphHopperRoutingAdapter;
import com.saferoute.routing.service.RoutingService;
import com.saferoute.safety.dto.CreateObservationRequest;
import com.saferoute.safety.dto.ReviewObservationRequest;
import com.saferoute.safety.dto.SafetyObservationDto;
import com.saferoute.safety.dto.ScoredRouteDto;
import com.saferoute.safety.entity.SafetyFactorObservation;
import com.saferoute.safety.entity.VerificationStatus;
import com.saferoute.safety.repository.SafetyFactorObservationRepository;
import com.saferoute.safety.service.SafetyObservationService;
import com.saferoute.safety.service.SafetyScoreCalculator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SafetyObservationServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private InMemoryRepoState repoState;
    private SafetyFactorObservationRepository repository;
    private StubHttpClient httpClient;
    private List<RouteCandidate> stubCandidates;
    private SafetyObservationService service;
    private RoutingService routingService;

    @BeforeEach
    void setUp() {
        repoState = new InMemoryRepoState();
        repository = createRepoProxy(repoState);
        httpClient = new StubHttpClient();
        stubCandidates = List.of();

        service = new SafetyObservationService(
                repository,
                objectMapper,
                "https://overpass-api.de/api/interpreter",
                httpClient
        );
        DevMockRoutingAdapter devAdapter = new DevMockRoutingAdapter(objectMapper) {
            @Override
            public List<RouteCandidate> calculateRoutes(RouteCalculationRequest request) {
                return stubCandidates;
            }
        };
        GraphHopperRoutingAdapter ghAdapter = new GraphHopperRoutingAdapter("http://localhost:8989", 5000L, "", objectMapper);
        routingService = new RoutingService(
                "dev-mock",
                "development",
                devAdapter,
                ghAdapter,
                new SafetyScoreCalculator(),
                repository
        );
    }

    @Test
    void submitObservationAlwaysStartsPendingAndComputesGeohashAndTtl() {
        UUID userId = UUID.randomUUID();
        CreateObservationRequest req = new CreateObservationRequest(
                12.9716, 77.5946, "MG Road",
                85.0, 60.0,
                true, true, true, 120.0,
                false, false, false, null,
                75.0,
                false, null,
                "Bright LED street lights", "https://example.com/photo.jpg",
                null
        );

        SafetyObservationDto dto = service.submitObservation(userId, req);

        assertEquals(VerificationStatus.PENDING, dto.verificationStatus());
        assertEquals("COMMUNITY_SUBMISSION", dto.provenance());
        assertEquals("12.972,77.595", dto.segmentGeohash());
        assertEquals(userId, dto.submittedByUserId());
        assertNotNull(dto.observedAt());
        assertNotNull(dto.expiresAt());
        assertEquals(30, Duration.between(dto.observedAt(), dto.expiresAt()).toDays());
    }

    @Test
    void submitObservationRejectsInvalidScoresAndTtl() {
        UUID userId = UUID.randomUUID();
        CreateObservationRequest badScore = new CreateObservationRequest(
                12.9716, 77.5946, "MG Road",
                120.0, null,
                false, false, false, null,
                false, false, false, null,
                null, false, null, null, null, 30
        );
        assertThrows(IllegalArgumentException.class, () -> service.submitObservation(userId, badScore));

        CreateObservationRequest badTtl = new CreateObservationRequest(
                12.9716, 77.5946, "MG Road",
                80.0, null,
                false, false, false, null,
                false, false, false, null,
                null, false, null, null, null, 181
        );
        assertThrows(IllegalArgumentException.class, () -> service.submitObservation(userId, badTtl));
    }

    @Test
    void reviewObservationUpdatesStatusAndReviewerAuditFields() {
        UUID obsId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        SafetyFactorObservation existing = new SafetyFactorObservation();
        existing.setId(obsId);
        existing.setVerificationStatus(VerificationStatus.PENDING);
        repoState.store.put(obsId, existing);

        SafetyObservationDto reviewed = service.reviewObservation(
                adminId, obsId, new ReviewObservationRequest(VerificationStatus.APPROVED, "Verified on-site"));

        assertEquals(VerificationStatus.APPROVED, reviewed.verificationStatus());
        assertEquals(adminId, reviewed.reviewedByUserId());
        assertNotNull(reviewed.reviewedAt());
        assertEquals("Verified on-site", reviewed.reviewNote());

        assertThrows(IllegalArgumentException.class, () ->
                service.reviewObservation(adminId, obsId, new ReviewObservationRequest(VerificationStatus.PENDING, "no-op")));
        assertThrows(ResourceNotFoundException.class, () ->
                service.reviewObservation(adminId, UUID.randomUUID(), new ReviewObservationRequest(VerificationStatus.REJECTED, "missing")));
    }

    @Test
    void pendingRejectedAndExpiredObservationsNeverInfluenceRoutingScore() {
        stubCandidates = List.of(new RouteCandidate(
                "dev-mock", "foot", 1000.0, 600.0, "{}",
                List.of(new GeoPoint(12.9716, 77.5946))
        ));
        RouteCalculationRequest req = new RouteCalculationRequest(12.9716, 77.5946, 12.9750, 77.5980, "foot", 3);

        SafetyFactorObservation pending = buildObservation(VerificationStatus.PENDING, OffsetDateTime.now(ZoneOffset.UTC).plusDays(10));
        SafetyFactorObservation rejected = buildObservation(VerificationStatus.REJECTED, OffsetDateTime.now(ZoneOffset.UTC).plusDays(10));
        SafetyFactorObservation expired = buildObservation(VerificationStatus.APPROVED, OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(5));
        repoState.overrideQueryResult = List.of(pending, rejected, expired);

        List<ScoredRouteDto> routes = routingService.calculateAndScoreRoutes(req);

        assertEquals(1, routes.size());
        assertEquals(0.0, routes.get(0).confidenceScore());
        assertEquals(50.00, routes.get(0).rawSafetyScore());
        assertTrue(repoState.approvedQueryCalled);
        assertEquals(0, repoState.legacyQueryCount);
    }

    @Test
    void approvedAndFreshObservationInfluencesRoutingScoreAndConfidence() {
        stubCandidates = List.of(new RouteCandidate(
                "dev-mock", "foot", 1000.0, 600.0, "{}",
                List.of(new GeoPoint(12.9716, 77.5946))
        ));
        RouteCalculationRequest req = new RouteCalculationRequest(12.9716, 77.5946, 12.9750, 77.5980, "foot", 3);

        SafetyFactorObservation approved = buildObservation(
                VerificationStatus.APPROVED,
                OffsetDateTime.now(ZoneOffset.UTC).plusDays(15)
        );
        repoState.overrideQueryResult = List.of(approved);

        List<ScoredRouteDto> routes = routingService.calculateAndScoreRoutes(req);

        assertEquals(1, routes.size());
        assertTrue(routes.get(0).confidenceScore() > 0.0);
        assertTrue(routes.get(0).rawSafetyScore() > 50.0);
    }

    @Test
    void parseOverpassJsonCreatesValidPendingObservations() {
        String overpassJson = """
                {
                  "elements": [
                    { "type": "node", "id": 1, "lat": 12.9716, "lon": 77.5946, "tags": { "highway": "street_lamp" } },
                    { "type": "node", "id": 2, "lat": 12.9717, "lon": 77.5947, "tags": { "man_made": "surveillance" } },
                    { "type": "way", "id": 3, "center": { "lat": 12.9718, "lon": 77.5948 }, "tags": { "amenity": "police", "name": "Cubbon Park PS", "opening_hours": "24/7" } },
                    { "type": "node", "id": 4, "lat": 12.9719, "lon": 77.5949, "tags": { "amenity": "hospital", "name": "St Martha Hospital", "opening_hours": "24/7" } }
                  ]
                }
                """;

        List<SafetyFactorObservation> parsed = service.parseOverpassJson(overpassJson, 12.9717, 77.5947);

        assertEquals(1, parsed.size());
        SafetyFactorObservation obs = parsed.get(0);
        assertEquals("12.972,77.595", obs.getSegmentGeohash());
        assertEquals("OSM_OVERPASS", obs.getProvenance());
        assertEquals(VerificationStatus.PENDING, obs.getVerificationStatus());
        assertEquals(25.0, obs.getLightingScore());
        assertEquals(35.0, obs.getCctvScore());
        assertTrue(obs.isPoliceVerified());
        assertTrue(obs.isPoliceOperational24x7());
        assertTrue(obs.isPolicePublicAccessible());
        assertTrue(obs.isHospitalVerified());
        assertTrue(obs.isHospitalOperational24x7());
        assertTrue(obs.isHospitalPublicAccessible());
    }

    @Test
    void overpassHttpFailureThrowsServiceUnavailableWithoutFabricatingData() {
        UUID adminId = UUID.randomUUID();
        httpClient.ioException = new IOException("Connection timed out");

        assertThrows(ServiceUnavailableException.class, () ->
                service.ingestFromOsmOverpass(adminId, 12.95, 77.58, 12.98, 77.61));
        assertEquals(0, repoState.saveAllCount);

        httpClient.ioException = null;
        httpClient.statusCode = 503;
        httpClient.body = "Service Unavailable";

        assertThrows(ServiceUnavailableException.class, () ->
                service.ingestFromOsmOverpass(adminId, 12.95, 77.58, 12.98, 77.61));
        assertEquals(0, repoState.saveAllCount);
    }

    @Test
    void overpassRejectsOversizedBoundingBox() {
        UUID adminId = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () ->
                service.ingestFromOsmOverpass(adminId, 12.90, 77.50, 12.96, 77.52));
        assertEquals(0, repoState.saveAllCount);
    }

    @Test
    void overpassFailoverSucceedsOnSecondEndpointAndDeduplicatesRepeatImports() {
        UUID adminId = UUID.randomUUID();
        StubHttpClient multiClient = new StubHttpClient();
        multiClient.statusByHost.put("ep1.test", 503);
        multiClient.statusByHost.put("ep2.test", 200);
        multiClient.body = """
                {
                  "elements": [
                    { "type": "node", "id": 1, "lat": 12.9716, "lon": 77.5946, "tags": { "highway": "street_lamp" } }
                  ]
                }
                """;
        SafetyObservationService multiService = new SafetyObservationService(
                createRepoProxy(repoState),
                new ObjectMapper(),
                List.of("https://ep1.test/api/interpreter", "https://ep2.test/api/interpreter"),
                "Womens-SafeRoute-Test/0.1",
                0L,
                60_000L,
                multiClient
        );

        List<SafetyObservationDto> first = multiService.ingestFromOsmOverpass(adminId, 12.970, 77.590, 12.975, 77.598);
        assertEquals(1, first.size());
        assertEquals(VerificationStatus.PENDING, first.get(0).verificationStatus());
        assertEquals("OSM_OVERPASS", first.get(0).provenance());
        assertEquals(2, multiClient.calledHosts.size());
        assertEquals("ep1.test", multiClient.calledHosts.get(0));
        assertEquals("ep2.test", multiClient.calledHosts.get(1));

        // Repeat import: ep1.test must be skipped due to cooldown, and existing cell must be deduplicated
        List<SafetyObservationDto> second = multiService.ingestFromOsmOverpass(adminId, 12.970, 77.590, 12.975, 77.598);
        assertEquals(0, second.size());
        assertEquals(3, multiClient.calledHosts.size());
        assertEquals("ep2.test", multiClient.calledHosts.get(2));
        assertEquals(1, repoState.store.size());
    }

    @Test
    void overpassMalformedJsonAndCooldownAllFailDoNotInsertObservations() {
        UUID adminId = UUID.randomUUID();
        httpClient.statusCode = 200;
        httpClient.body = "{not-valid-json";
        assertThrows(ServiceUnavailableException.class, () ->
                service.ingestFromOsmOverpass(adminId, 12.970, 77.590, 12.975, 77.598));
        assertEquals(0, repoState.store.size());

        StubHttpClient failingClient = new StubHttpClient();
        failingClient.statusByHost.put("ep1.test", 429);
        SafetyObservationService cooldownService = new SafetyObservationService(
                createRepoProxy(repoState),
                new ObjectMapper(),
                List.of("https://ep1.test/api/interpreter"),
                "Womens-SafeRoute-Test/0.1",
                0L,
                60_000L,
                failingClient
        );
        assertThrows(ServiceUnavailableException.class, () ->
                cooldownService.ingestFromOsmOverpass(adminId, 12.970, 77.590, 12.975, 77.598));
        assertEquals(1, failingClient.calledHosts.size());

        // Immediate retry while in cooldown must fail fast without calling ep1.test again
        assertThrows(ServiceUnavailableException.class, () ->
                cooldownService.ingestFromOsmOverpass(adminId, 12.970, 77.590, 12.975, 77.598));
        assertEquals(1, failingClient.calledHosts.size());
    }

    @Test
    void safetyScoringIntegrityCoversPendingApprovedRejectedExpiredAndInsufficientEvidence() {
        stubCandidates = List.of(new RouteCandidate(
                "dev-mock", "foot", 1000.0, 600.0, "{}",
                List.of(new GeoPoint(12.9716, 77.5946))
        ));
        RouteCalculationRequest req = new RouteCalculationRequest(12.9716, 77.5946, 12.9750, 77.5980, "foot", 3);
        OffsetDateTime future = OffsetDateTime.now(ZoneOffset.UTC).plusDays(10);
        OffsetDateTime past = OffsetDateTime.now(ZoneOffset.UTC).minusHours(1);

        // 1. PENDING -> 0% confidence, neutral 50.0
        repoState.overrideQueryResult = List.of(buildObservation(VerificationStatus.PENDING, future));
        ScoredRouteDto pendingRoute = routingService.calculateAndScoreRoutes(req).get(0);
        assertEquals(0.0, pendingRoute.confidenceScore());
        assertEquals(50.0, pendingRoute.rawSafetyScore());
        assertEquals(5, pendingRoute.missingDataIndicators().size());

        // 2. REJECTED -> 0% confidence, neutral 50.0
        repoState.overrideQueryResult = List.of(buildObservation(VerificationStatus.REJECTED, future));
        ScoredRouteDto rejectedRoute = routingService.calculateAndScoreRoutes(req).get(0);
        assertEquals(0.0, rejectedRoute.confidenceScore());
        assertEquals(50.0, rejectedRoute.rawSafetyScore());

        // 3. EXPIRED APPROVED -> 0% confidence, neutral 50.0
        repoState.overrideQueryResult = List.of(buildObservation(VerificationStatus.APPROVED, past));
        ScoredRouteDto expiredRoute = routingService.calculateAndScoreRoutes(req).get(0);
        assertEquals(0.0, expiredRoute.confidenceScore());
        assertEquals(50.0, expiredRoute.rawSafetyScore());

        // 4. APPROVED with insufficient evidence (no populated factors) -> 0% confidence, all 5 UNKNOWN
        SafetyFactorObservation emptyApproved = new SafetyFactorObservation();
        emptyApproved.setSegmentGeohash("12.972,77.595");
        emptyApproved.setVerificationStatus(VerificationStatus.APPROVED);
        emptyApproved.setObservedAt(OffsetDateTime.now(ZoneOffset.UTC));
        emptyApproved.setExpiresAt(future);
        repoState.overrideQueryResult = List.of(emptyApproved);
        ScoredRouteDto insufficientRoute = routingService.calculateAndScoreRoutes(req).get(0);
        assertEquals(0.0, insufficientRoute.confidenceScore());
        assertEquals(50.0, insufficientRoute.rawSafetyScore());
        assertEquals(5, insufficientRoute.missingDataIndicators().size());

        // 5. APPROVED with partial evidence (lighting only, 70.0) -> confidence 0.35, 4 missing indicators
        SafetyFactorObservation lightingOnly = new SafetyFactorObservation();
        lightingOnly.setSegmentGeohash("12.972,77.595");
        lightingOnly.setLightingScore(70.0);
        lightingOnly.setVerificationStatus(VerificationStatus.APPROVED);
        lightingOnly.setObservedAt(OffsetDateTime.now(ZoneOffset.UTC));
        lightingOnly.setExpiresAt(future);
        repoState.overrideQueryResult = List.of(lightingOnly);
        ScoredRouteDto partialRoute = routingService.calculateAndScoreRoutes(req).get(0);
        assertEquals(0.35, partialRoute.confidenceScore());
        assertEquals(4, partialRoute.missingDataIndicators().size());
        assertFalse(partialRoute.missingDataIndicators().contains("STREET_LIGHTING_UNKNOWN"));
    }

    private static SafetyFactorObservation buildObservation(VerificationStatus status, OffsetDateTime expiresAt) {
        SafetyFactorObservation obs = new SafetyFactorObservation();
        obs.setSegmentGeohash("12.972,77.595");
        obs.setLightingScore(1.0);
        obs.setCctvScore(1.0);
        obs.setPoliceVerified(true);
        obs.setPoliceOperational24x7(true);
        obs.setPolicePublicAccessible(true);
        obs.setPoliceDistanceMeters(100.0);
        obs.setHospitalVerified(true);
        obs.setHospitalOperational24x7(true);
        obs.setHospitalPublicAccessible(true);
        obs.setHospitalDistanceMeters(100.0);
        obs.setPublicActivityScore(1.0);
        obs.setObservedAt(OffsetDateTime.now(ZoneOffset.UTC).minusHours(1));
        obs.setExpiresAt(expiresAt);
        obs.setVerificationStatus(status);
        obs.setProvenance("COMMUNITY_SUBMISSION");
        return obs;
    }

    private static final class InMemoryRepoState {
        final Map<UUID, SafetyFactorObservation> store = new HashMap<>();
        List<SafetyFactorObservation> overrideQueryResult;
        boolean approvedQueryCalled;
        int legacyQueryCount;
        int saveAllCount;
    }

    private static SafetyFactorObservationRepository createRepoProxy(InMemoryRepoState state) {
        return (SafetyFactorObservationRepository) Proxy.newProxyInstance(
                SafetyFactorObservationRepository.class.getClassLoader(),
                new Class<?>[]{SafetyFactorObservationRepository.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "save" -> {
                            SafetyFactorObservation obs = (SafetyFactorObservation) args[0];
                            if (obs.getId() == null) {
                                obs.setId(UUID.randomUUID());
                            }
                            state.store.put(obs.getId(), obs);
                            return obs;
                        }
                        case "saveAll" -> {
                            state.saveAllCount++;
                            Iterable<?> items = (Iterable<?>) args[0];
                            List<SafetyFactorObservation> saved = new ArrayList<>();
                            for (Object item : items) {
                                SafetyFactorObservation obs = (SafetyFactorObservation) item;
                                if (obs.getId() == null) {
                                    obs.setId(UUID.randomUUID());
                                }
                                state.store.put(obs.getId(), obs);
                                saved.add(obs);
                            }
                            return saved;
                        }
                        case "findById" -> {
                            UUID id = (UUID) args[0];
                            return Optional.ofNullable(state.store.get(id));
                        }
                        case "findBySegmentGeohashIn" -> {
                            state.legacyQueryCount++;
                            return List.of();
                        }
                        case "findBySegmentGeohashInAndVerificationStatusAndExpiresAtAfter" -> {
                            state.approvedQueryCalled = true;
                            if (state.overrideQueryResult != null) {
                                return state.overrideQueryResult;
                            }
                            return List.of();
                        }
                        case "findBySegmentGeohashInAndProvenanceAndExpiresAtAfter" -> {
                            @SuppressWarnings("unchecked")
                            List<String> keys = (List<String>) args[0];
                            String prov = (String) args[1];
                            OffsetDateTime now = (OffsetDateTime) args[2];
                            return state.store.values().stream()
                                    .filter(o -> keys.contains(o.getSegmentGeohash()))
                                    .filter(o -> prov.equals(o.getProvenance()))
                                    .filter(o -> o.getExpiresAt() != null && o.getExpiresAt().isAfter(now))
                                    .toList();
                        }
                        default -> throw new UnsupportedOperationException("Unexpected method: " + method.getName());
                    }
                }
        );
    }

    private static final class StubHttpClient extends HttpClient {
        IOException ioException;
        int statusCode = 200;
        String body = "{}";
        final Map<String, Integer> statusByHost = new HashMap<>();
        final List<String> calledHosts = new ArrayList<>();

        @Override public Optional<CookieHandler> cookieHandler() { return Optional.empty(); }
        @Override public Optional<Duration> connectTimeout() { return Optional.empty(); }
        @Override public Redirect followRedirects() { return Redirect.NEVER; }
        @Override public Optional<ProxySelector> proxy() { return Optional.empty(); }
        @Override public SSLContext sslContext() { return null; }
        @Override public SSLParameters sslParameters() { return null; }
        @Override public Optional<Authenticator> authenticator() { return Optional.empty(); }
        @Override public Version version() { return Version.HTTP_1_1; }
        @Override public Optional<Executor> executor() { return Optional.empty(); }

        @Override
        @SuppressWarnings("unchecked")
        public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> responseBodyHandler)
                throws IOException {
            String host = request.uri().getHost();
            calledHosts.add(host);
            if (ioException != null) {
                throw ioException;
            }
            int code = statusByHost.getOrDefault(host, statusCode);
            return (HttpResponse<T>) new HttpResponse<String>() {
                @Override public int statusCode() { return code; }
                @Override public HttpRequest request() { return request; }
                @Override public Optional<HttpResponse<String>> previousResponse() { return Optional.empty(); }
                @Override public HttpHeaders headers() { return HttpHeaders.of(Map.of(), (k, v) -> true); }
                @Override public String body() { return body; }
                @Override public Optional<SSLSession> sslSession() { return Optional.empty(); }
                @Override public URI uri() { return request.uri(); }
                @Override public Version version() { return Version.HTTP_1_1; }
            };
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, HttpResponse.BodyHandler<T> responseBodyHandler) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, HttpResponse.BodyHandler<T> responseBodyHandler, HttpResponse.PushPromiseHandler<T> pushPromiseHandler) {
            throw new UnsupportedOperationException();
        }
    }
}
