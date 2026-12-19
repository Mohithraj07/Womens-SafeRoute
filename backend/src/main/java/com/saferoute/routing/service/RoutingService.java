package com.saferoute.routing.service;

import com.saferoute.common.exception.ServiceUnavailableException;
import com.saferoute.routing.dto.GeoPoint;
import com.saferoute.routing.dto.RouteCalculationRequest;
import com.saferoute.routing.dto.RouteCandidate;
import com.saferoute.safety.dto.FacilitySignal;
import com.saferoute.safety.dto.ScoredRouteDto;
import com.saferoute.safety.dto.SegmentSafetyInput;
import com.saferoute.safety.entity.SafetyFactorObservation;
import com.saferoute.safety.entity.VerificationStatus;
import com.saferoute.safety.repository.SafetyFactorObservationRepository;
import com.saferoute.safety.service.SafetyScoreCalculator;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class RoutingService {

    private final String configuredProvider;
    private final String appEnvironment;
    private final DevMockRoutingAdapter devMockRoutingAdapter;
    private final GraphHopperRoutingAdapter graphHopperRoutingAdapter;
    private final SafetyScoreCalculator safetyScoreCalculator;
    private final SafetyFactorObservationRepository safetyRepository;

    public RoutingService(
            @Value("${saferoute.routing.provider:dev-mock}") String configuredProvider,
            @Value("${saferoute.environment:development}") String appEnvironment,
            DevMockRoutingAdapter devMockRoutingAdapter,
            GraphHopperRoutingAdapter graphHopperRoutingAdapter,
            SafetyScoreCalculator safetyScoreCalculator,
            SafetyFactorObservationRepository safetyRepository) {
        this.configuredProvider = configuredProvider;
        this.appEnvironment = appEnvironment;
        this.devMockRoutingAdapter = devMockRoutingAdapter;
        this.graphHopperRoutingAdapter = graphHopperRoutingAdapter;
        this.safetyScoreCalculator = safetyScoreCalculator;
        this.safetyRepository = safetyRepository;
    }

    @PostConstruct
    void validateProductionIsolation() {
        if ("production".equalsIgnoreCase(appEnvironment) && "dev-mock".equalsIgnoreCase(configuredProvider)) {
            throw new IllegalStateException("DevMockRoutingAdapter is forbidden in production environment");
        }
    }

    public RoutingProvider activeProvider() {
        if ("graphhopper".equalsIgnoreCase(configuredProvider)) {
            return graphHopperRoutingAdapter;
        }
        if ("dev-mock".equalsIgnoreCase(configuredProvider)) {
            if ("production".equalsIgnoreCase(appEnvironment)) {
                throw new IllegalStateException("DevMockRoutingAdapter is forbidden in production");
            }
            return devMockRoutingAdapter;
        }
        throw new ServiceUnavailableException("Unsupported routing provider configured: " + configuredProvider);
    }

    public List<ScoredRouteDto> calculateAndScoreRoutes(RouteCalculationRequest request) {
        RoutingProvider provider = activeProvider();
        List<RouteCandidate> candidates = provider.calculateRoutes(request);
        if (candidates == null || candidates.isEmpty()) {
            throw new ServiceUnavailableException("No route alternatives could be calculated");
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<List<SegmentSafetyInput>> segmentInputs = new ArrayList<>(candidates.size());
        for (RouteCandidate candidate : candidates) {
            segmentInputs.add(buildSegmentInputs(candidate, now));
        }
        return safetyScoreCalculator.scoreAndRank(candidates, segmentInputs);
    }

    private List<SegmentSafetyInput> buildSegmentInputs(RouteCandidate candidate, OffsetDateTime now) {
        List<GeoPoint> pts = candidate.points();
        if (pts == null || pts.isEmpty()) {
            return List.of(SegmentSafetyInput.allUnknown(candidate.distanceMeters()));
        }
        List<String> keys = pts.stream()
                .map(p -> String.format(Locale.ROOT, "%.3f,%.3f", p.lat(), p.lng()))
                .distinct()
                .toList();
        List<SafetyFactorObservation> observations = safetyRepository
                .findBySegmentGeohashInAndVerificationStatusAndExpiresAtAfter(keys, VerificationStatus.APPROVED, now)
                .stream()
                .filter(obs -> obs.getVerificationStatus() == VerificationStatus.APPROVED
                        && obs.getExpiresAt() != null
                        && obs.getExpiresAt().isAfter(now))
                .toList();
        if (observations.isEmpty()) {
            return List.of(SegmentSafetyInput.allUnknown(candidate.distanceMeters()));
        }

        double segLen = Math.max(1.0, candidate.distanceMeters() / observations.size());
        return observations.stream().map(obs -> {
            return new SegmentSafetyInput(
                    segLen,
                    obs.getLightingScore(), obs.getLightingScore() != null,
                    obs.getCctvScore(), obs.getCctvScore() != null,
                    new FacilitySignal(
                            obs.isPoliceVerified(),
                            obs.isPoliceOperational24x7(),
                            obs.isPolicePublicAccessible(),
                            obs.getPoliceDistanceMeters(),
                            true
                    ),
                    new FacilitySignal(
                            obs.isHospitalVerified(),
                            obs.isHospitalOperational24x7(),
                            obs.isHospitalPublicAccessible(),
                            obs.getHospitalDistanceMeters(),
                            true
                    ),
                    obs.getPublicActivityScore(), obs.getPublicActivityScore() != null,
                    obs.isSeriousHazard(),
                    obs.getHazardDescription()
            );
        }).toList();
    }
}
