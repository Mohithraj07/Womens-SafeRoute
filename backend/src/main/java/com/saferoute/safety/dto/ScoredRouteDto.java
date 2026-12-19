package com.saferoute.safety.dto;

import java.util.List;

public record ScoredRouteDto(
        int candidateIndex,
        String providerName,
        String profile,
        double distanceMeters,
        double durationSeconds,
        String geometryGeoJson,
        double rawSafetyScore,
        double normalizedTimeScore,
        double normalizedDistanceScore,
        double balancedScore,
        double confidenceScore,
        boolean hazardWarningRequired,
        boolean hazardExcluded,
        List<String> missingDataIndicators,
        String safetyDisclaimer
) {
}
