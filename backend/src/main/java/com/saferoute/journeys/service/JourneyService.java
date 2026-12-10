package com.saferoute.journeys.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.audit.service.AuditPseudonymizationService;
import com.saferoute.common.exception.ResourceNotFoundException;
import com.saferoute.contacts.entity.EmergencyContact;
import com.saferoute.contacts.exception.ContactException;
import com.saferoute.contacts.repository.EmergencyContactRepository;
import com.saferoute.incidents.entity.IncidentEvidenceHold;
import com.saferoute.incidents.repository.IncidentEvidenceHoldRepository;
import com.saferoute.journeys.entity.Journey;
import com.saferoute.journeys.entity.JourneyRoute;
import com.saferoute.journeys.entity.JourneyStatus;
import com.saferoute.journeys.entity.RouteDeviationEvent;
import com.saferoute.journeys.repository.JourneyRepository;
import com.saferoute.journeys.repository.JourneyRouteRepository;
import com.saferoute.journeys.repository.RouteDeviationEventRepository;
import com.saferoute.location.entity.LocationShare;
import com.saferoute.location.entity.LocationShareActivationToken;
import com.saferoute.location.entity.LocationUpdate;
import com.saferoute.location.repository.LocationShareActivationTokenRepository;
import com.saferoute.location.repository.LocationShareRepository;
import com.saferoute.location.repository.LocationUpdateRepository;
import com.saferoute.location.service.RecipientWebSocketHandler;
import com.saferoute.location.service.RevocationBarrierService;
import com.saferoute.notifications.service.OtpCryptoService;
import com.saferoute.routing.dto.GeoPoint;
import com.saferoute.routing.dto.RouteCalculationRequest;
import com.saferoute.routing.service.RoutingService;
import com.saferoute.safety.dto.ScoredRouteDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class JourneyService {

    private static final String REDIS_LATEST_PREFIX = "journey:latest:";

    private final JourneyRepository journeyRepository;
    private final JourneyRouteRepository routeRepository;
    private final LocationUpdateRepository locationUpdateRepository;
    private final RouteDeviationEventRepository deviationEventRepository;
    private final IncidentEvidenceHoldRepository holdRepository;
    private final LocationShareRepository shareRepository;
    private final LocationShareActivationTokenRepository activationTokenRepository;
    private final EmergencyContactRepository contactRepository;
    private final RoutingService routingService;
    private final RouteDeviationDetector deviationDetector;
    private final RevocationBarrierService revocationBarrierService;
    private final RecipientWebSocketHandler webSocketHandler;
    private final OtpCryptoService cryptoService;
    private final AuditPseudonymizationService auditService;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate txTemplate;
    private final long defaultShareHours;

    public JourneyService(
            JourneyRepository journeyRepository,
            JourneyRouteRepository routeRepository,
            LocationUpdateRepository locationUpdateRepository,
            RouteDeviationEventRepository deviationEventRepository,
            IncidentEvidenceHoldRepository holdRepository,
            LocationShareRepository shareRepository,
            LocationShareActivationTokenRepository activationTokenRepository,
            EmergencyContactRepository contactRepository,
            RoutingService routingService,
            RouteDeviationDetector deviationDetector,
            RevocationBarrierService revocationBarrierService,
            RecipientWebSocketHandler webSocketHandler,
            OtpCryptoService cryptoService,
            AuditPseudonymizationService auditService,
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            PlatformTransactionManager txManager,
            @Value("${saferoute.recipient.share-default-hours:4}") long defaultShareHours) {
        this.journeyRepository = journeyRepository;
        this.routeRepository = routeRepository;
        this.locationUpdateRepository = locationUpdateRepository;
        this.deviationEventRepository = deviationEventRepository;
        this.holdRepository = holdRepository;
        this.shareRepository = shareRepository;
        this.activationTokenRepository = activationTokenRepository;
        this.contactRepository = contactRepository;
        this.routingService = routingService;
        this.deviationDetector = deviationDetector;
        this.revocationBarrierService = revocationBarrierService;
        this.webSocketHandler = webSocketHandler;
        this.cryptoService = cryptoService;
        this.auditService = auditService;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.txTemplate = new TransactionTemplate(txManager);
        this.defaultShareHours = defaultShareHours;
    }

    public record JourneyDetail(
            Journey journey,
            List<JourneyRoute> routes,
            LocationUpdate latestLocation,
            List<RouteDeviationEvent> deviations,
            List<LocationShare> shares
    ) {}

    public record LocationIngestResult(
            LocationUpdate update,
            RouteDeviationDetector.DeviationEvaluation deviationEvaluation
    ) {}

    public record ShareCreationResult(
            LocationShare share,
            String activationToken
    ) {}

    @Transactional
    public JourneyDetail planJourney(
            UUID ownerUserId,
            double originLat, double originLng, String originLabel,
            double destLat, double destLng, String destLabel,
            String profile) {

        List<ScoredRouteDto> scoredRoutes = routingService.calculateAndScoreRoutes(
                new RouteCalculationRequest(originLat, originLng, destLat, destLng,
                        profile == null || profile.isBlank() ? "foot" : profile, 3));

        Journey journey = new Journey();
        journey.setOwnerUserId(ownerUserId);
        journey.setStatus(JourneyStatus.PLANNED);
        journey.setOriginLat(originLat);
        journey.setOriginLng(originLng);
        journey.setOriginLabel(originLabel);
        journey.setDestinationLat(destLat);
        journey.setDestinationLng(destLng);
        journey.setDestinationLabel(destLabel);
        Journey savedJourney = journeyRepository.save(journey);

        List<JourneyRoute> savedRoutes = new ArrayList<>();
        UUID selectedId = null;
        for (int i = 0; i < scoredRoutes.size(); i++) {
            ScoredRouteDto dto = scoredRoutes.get(i);
            JourneyRoute route = new JourneyRoute();
            route.setJourneyId(savedJourney.getId());
            route.setProviderName(dto.providerName());
            route.setRouteProfile(dto.profile());
            route.setRouteGeometryGeoJson(dto.geometryGeoJson());
            route.setDistanceMeters(dto.distanceMeters());
            route.setDurationSeconds(dto.durationSeconds());
            route.setRawSafetyScore(BigDecimal.valueOf(dto.rawSafetyScore()));
            route.setNormalizedTimeScore(BigDecimal.valueOf(dto.normalizedTimeScore()));
            route.setNormalizedDistanceScore(BigDecimal.valueOf(dto.normalizedDistanceScore()));
            route.setBalancedScore(BigDecimal.valueOf(dto.balancedScore()));
            route.setConfidenceScore(BigDecimal.valueOf(dto.confidenceScore()));
            route.setHazardWarningRequired(dto.hazardWarningRequired());
            route.setHazardExcluded(dto.hazardExcluded());
            route.setMissingDataIndicators(String.join(",", dto.missingDataIndicators()));
            boolean isSelected = (i == 0 && !dto.hazardExcluded());
            route.setSelected(isSelected);
            JourneyRoute persisted = routeRepository.save(route);
            if (isSelected) {
                selectedId = persisted.getId();
            }
            savedRoutes.add(persisted);
        }
        if (selectedId == null && !savedRoutes.isEmpty()) {
            savedRoutes.get(0).setSelected(true);
            routeRepository.save(savedRoutes.get(0));
            selectedId = savedRoutes.get(0).getId();
        }
        savedJourney.setSelectedRouteId(selectedId);
        journeyRepository.save(savedJourney);

        return new JourneyDetail(savedJourney, savedRoutes, null, List.of(), List.of());
    }

    public List<Journey> listJourneys(UUID ownerUserId) {
        return journeyRepository.findByOwnerUserIdOrderByCreatedAtDesc(ownerUserId);
    }

    public JourneyDetail getJourneyDetail(UUID ownerUserId, UUID journeyId) {
        Journey journey = journeyRepository.findByIdAndOwnerUserId(journeyId, ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Journey not found"));
        List<JourneyRoute> routes = routeRepository.findByJourneyIdOrderByBalancedScoreDesc(journeyId);
        LocationUpdate latest = locationUpdateRepository.findTopByJourneyIdOrderByRecordedAtDesc(journeyId).orElse(null);
        List<RouteDeviationEvent> deviations = deviationEventRepository.findByJourneyIdOrderByDetectedAtDesc(journeyId);
        List<LocationShare> shares = shareRepository.findByJourneyIdAndOwnerUserId(journeyId, ownerUserId);
        return new JourneyDetail(journey, routes, latest, deviations, shares);
    }

    @Transactional
    public Journey startJourney(UUID ownerUserId, UUID journeyId, UUID routeId) {
        Journey journey = journeyRepository.findByIdAndOwnerUserIdForUpdate(journeyId, ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Journey not found"));
        if (journey.getStatus() == JourneyStatus.COMPLETED || journey.getStatus() == JourneyStatus.CANCELLED) {
            throw new IllegalArgumentException("Completed or cancelled journey cannot be started");
        }
        if (routeId != null) {
            JourneyRoute route = routeRepository.findByIdAndJourneyId(routeId, journeyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Route not found for journey"));
            journey.setSelectedRouteId(route.getId());
        }
        if (journey.getStatus() == JourneyStatus.PLANNED) {
            journey.setStatus(JourneyStatus.ACTIVE);
            journey.setStartedAt(OffsetDateTime.now(ZoneOffset.UTC));
        }
        return journeyRepository.save(journey);
    }

    public Journey endJourney(UUID ownerUserId, UUID journeyId, JourneyStatus targetStatus) {
        Journey updated = txTemplate.execute(status -> updateEndStatus(ownerUserId, journeyId, targetStatus));
        safeRedisDelete(REDIS_LATEST_PREFIX + journeyId);
        List<LocationShare> activeShares = shareRepository.findByJourneyIdAndRevocationState(
                journeyId, LocationShare.RevocationState.ACTIVE);
        for (LocationShare s : activeShares) {
            revocationBarrierService.revokeShare(s.getId());
        }
        return updated;
    }

    protected Journey updateEndStatus(UUID ownerUserId, UUID journeyId, JourneyStatus targetStatus) {
        Journey journey = journeyRepository.findByIdAndOwnerUserIdForUpdate(journeyId, ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Journey not found"));
        if (journey.getStatus() == JourneyStatus.COMPLETED || journey.getStatus() == JourneyStatus.CANCELLED) {
            return journey;
        }
        journey.setStatus(targetStatus);
        journey.setEndedAt(OffsetDateTime.now(ZoneOffset.UTC));
        return journeyRepository.save(journey);
    }

    @Transactional
    public LocationIngestResult ingestLocation(
            UUID ownerUserId,
            UUID journeyId,
            double latitude,
            double longitude,
            double accuracyMeters,
            Double speedMps,
            OffsetDateTime recordedAt) {

        Journey journey = journeyRepository.findByIdAndOwnerUserIdForUpdate(journeyId, ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Journey not found"));
        if (journey.getStatus() != JourneyStatus.ACTIVE) {
            throw new IllegalArgumentException("Location updates are only accepted for ACTIVE journeys");
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime effectiveRecordedAt = recordedAt != null ? recordedAt : now;

        LocationUpdate previous = locationUpdateRepository.findTopByJourneyIdOrderByRecordedAtDesc(journeyId)
                .orElse(null);
        GeoPoint prevPoint = previous != null ? new GeoPoint(previous.getLatitude(), previous.getLongitude()) : null;
        OffsetDateTime prevTime = previous != null ? previous.getRecordedAt() : null;

        List<GeoPoint> routePoints = loadSelectedRoutePoints(journey);
        RouteDeviationDetector.DeviationEvaluation eval = deviationDetector.evaluate(
                journey, routePoints, latitude, longitude, accuracyMeters,
                effectiveRecordedAt, now, prevPoint, prevTime);

        journeyRepository.save(journey);

        LocationUpdate update = new LocationUpdate();
        update.setJourneyId(journeyId);
        update.setOwnerUserId(ownerUserId);
        update.setLatitude(latitude);
        update.setLongitude(longitude);
        update.setAccuracyMeters(accuracyMeters);
        update.setSpeedMps(speedMps);
        update.setRecordedAt(effectiveRecordedAt);
        update.setReceivedAt(now);
        update.setQualifyingForDeviation(eval.qualifyingReading());
        update.setDistanceFromRouteMeters(eval.distanceFromRouteMeters());
        update.setIncidentHold(journey.isIncidentHold());
        LocationUpdate saved = locationUpdateRepository.save(update);

        if (eval.deviationTriggered()) {
            RouteDeviationEvent event = new RouteDeviationEvent();
            event.setJourneyId(journeyId);
            event.setOwnerUserId(ownerUserId);
            event.setDistanceMeters(eval.distanceFromRouteMeters());
            event.setConsecutiveCount(eval.updatedDeviationCount());
            event.setEventStatus("DETECTED");
            event.setDetectedAt(now);
            deviationEventRepository.save(event);
        } else if (eval.resolvedReturnedToRoute()) {
            RouteDeviationEvent event = new RouteDeviationEvent();
            event.setJourneyId(journeyId);
            event.setOwnerUserId(ownerUserId);
            event.setDistanceMeters(eval.distanceFromRouteMeters());
            event.setConsecutiveCount(0);
            event.setEventStatus("RESOLVED_RETURNED_TO_ROUTE");
            event.setDetectedAt(now);
            event.setResolvedAt(now);
            deviationEventRepository.save(event);
        }

        cacheLatestLocation(journeyId, latitude, longitude, accuracyMeters, effectiveRecordedAt);
        webSocketHandler.broadcastLocationToAuthorizedRecipients(
                journeyId, latitude, longitude, accuracyMeters, effectiveRecordedAt);

        return new LocationIngestResult(saved, eval);
    }

    @Transactional
    public IncidentEvidenceHold placeIncidentHold(
            UUID ownerUserId, UUID journeyId, String holdType, String reason, int retainDays) {
        Journey journey = journeyRepository.findByIdAndOwnerUserIdForUpdate(journeyId, ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Journey not found"));
        journey.setIncidentHold(true);
        journey.setIncidentHoldReason(reason);
        journeyRepository.save(journey);

        IncidentEvidenceHold hold = new IncidentEvidenceHold();
        hold.setJourneyId(journeyId);
        hold.setOwnerUserId(ownerUserId);
        hold.setHoldType(holdType);
        hold.setReason(reason);
        hold.setActive(true);
        hold.setRetainUntil(OffsetDateTime.now(ZoneOffset.UTC).plusDays(Math.max(1, retainDays)));
        hold.setCreatedBy(ownerUserId);
        return holdRepository.save(hold);
    }

    @Transactional
    public ShareCreationResult createLocationShare(
            UUID ownerUserId, UUID journeyId, UUID contactId, Integer durationHours) {
        Journey journey = journeyRepository.findByIdAndOwnerUserId(journeyId, ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Journey not found"));
        if (journey.getStatus() == JourneyStatus.COMPLETED || journey.getStatus() == JourneyStatus.CANCELLED) {
            throw new IllegalArgumentException("Cannot share a completed or cancelled journey");
        }

        EmergencyContact contact = contactRepository.findByIdAndOwnerUserId(contactId, ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Emergency contact not found"));
        if (!contact.isLiveLocationSharingEligible()) {
            throw new ContactException(HttpStatus.FORBIDDEN,
                    "Emergency contact must be active, verified, and have accepted live-location sharing consent");
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        long hours = durationHours != null && durationHours > 0 ? Math.min(24, durationHours) : defaultShareHours;
        OffsetDateTime expiresAt = now.plusHours(hours);

        LocationShare share = new LocationShare();
        share.setJourneyId(journeyId);
        share.setOwnerUserId(ownerUserId);
        share.setContactId(contactId);
        share.setRevocationState(LocationShare.RevocationState.ACTIVE);
        share.setAuthVersion(1L);
        share.setExpiresAt(expiresAt);
        LocationShare savedShare = shareRepository.save(share);

        String rawToken = cryptoService.generateHighEntropyToken();
        LocationShareActivationToken token = new LocationShareActivationToken();
        token.setShareId(savedShare.getId());
        token.setTokenHmac(cryptoService.hmacSha256(rawToken));
        token.setExpiresAt(expiresAt);
        activationTokenRepository.save(token);

        auditService.recordEvent(savedShare.getId(), ownerUserId, contactId, "SHARE_CREATED");
        return new ShareCreationResult(savedShare, rawToken);
    }

    public RevocationBarrierService.RevocationResult revokeLocationShare(UUID ownerUserId, UUID journeyId, UUID shareId) {
        LocationShare share = shareRepository.findByIdAndOwnerUserId(shareId, ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Location share not found"));
        if (!share.getJourneyId().equals(journeyId)) {
            throw new ResourceNotFoundException("Location share not found for journey");
        }
        RevocationBarrierService.RevocationResult result = revocationBarrierService.revokeShare(shareId);
        auditService.recordEvent(shareId, ownerUserId, share.getContactId(), "SHARE_REVOKED");
        return result;
    }

    private List<GeoPoint> loadSelectedRoutePoints(Journey journey) {
        if (journey.getSelectedRouteId() == null) {
            return List.of();
        }
        JourneyRoute route = routeRepository.findById(journey.getSelectedRouteId()).orElse(null);
        if (route == null || route.getRouteGeometryGeoJson() == null) {
            return List.of();
        }
        try {
            JsonNode coords = objectMapper.readTree(route.getRouteGeometryGeoJson()).path("coordinates");
            List<GeoPoint> pts = new ArrayList<>();
            if (coords.isArray()) {
                for (JsonNode c : coords) {
                    if (c.isArray() && c.size() >= 2) {
                        pts.add(new GeoPoint(c.get(1).asDouble(), c.get(0).asDouble()));
                    }
                }
            }
            return pts;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private void cacheLatestLocation(UUID journeyId, double lat, double lng, double accuracy, OffsetDateTime recordedAt) {
        try {
            String json = objectMapper.writeValueAsString(Map.of(
                    "journeyId", journeyId.toString(),
                    "latitude", lat,
                    "longitude", lng,
                    "accuracyMeters", accuracy,
                    "recordedAt", recordedAt.toString()
            ));
            redisTemplate.opsForValue().set(REDIS_LATEST_PREFIX + journeyId, json, Duration.ofMinutes(15));
        } catch (Exception ignored) {
            // Redis cache failure does not fail persistent location ingestion
        }
    }

    private void safeRedisDelete(String key) {
        try {
            redisTemplate.delete(key);
        } catch (Exception ignored) {
        }
    }
}
