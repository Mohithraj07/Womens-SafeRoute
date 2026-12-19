package com.saferoute.journeys.service;

import com.saferoute.journeys.entity.Journey;
import com.saferoute.routing.dto.GeoPoint;
import com.saferoute.routing.service.DevMockRoutingAdapter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Deterministic route-deviation detector.
 * Approved thresholds: 75.0m deviation, 3 consecutive qualifying readings,
 * accuracy <= 50m, staleness <= 60s, hysteresis reset <= 65m, duplicate-alert cooldown.
 */
@Service
public class RouteDeviationDetector {

    private static final double MAX_PLAUSIBLE_SPEED_MPS = 55.0; // ~198 km/h upper bound

    private final double deviationThresholdMeters;
    private final double hysteresisResetMeters;
    private final int requiredConsecutiveReadings;
    private final double maxAccuracyMeters;
    private final long maxStalenessSeconds;
    private final long alertCooldownSeconds;

    public RouteDeviationDetector(
            @Value("${saferoute.deviation.threshold-meters:75.0}") double deviationThresholdMeters,
            @Value("${saferoute.deviation.hysteresis-reset-meters:65.0}") double hysteresisResetMeters,
            @Value("${saferoute.deviation.consecutive-readings:3}") int requiredConsecutiveReadings,
            @Value("${saferoute.deviation.max-accuracy-meters:50.0}") double maxAccuracyMeters,
            @Value("${saferoute.deviation.max-staleness-seconds:60}") long maxStalenessSeconds,
            @Value("${saferoute.deviation.alert-cooldown-seconds:120}") long alertCooldownSeconds) {
        this.deviationThresholdMeters = deviationThresholdMeters;
        this.hysteresisResetMeters = hysteresisResetMeters;
        this.requiredConsecutiveReadings = requiredConsecutiveReadings;
        this.maxAccuracyMeters = maxAccuracyMeters;
        this.maxStalenessSeconds = maxStalenessSeconds;
        this.alertCooldownSeconds = alertCooldownSeconds;
    }

    public record DeviationEvaluation(
            boolean qualifyingReading,
            double distanceFromRouteMeters,
            int updatedDeviationCount,
            boolean deviationTriggered,
            boolean resolvedReturnedToRoute
    ) {
    }

    public DeviationEvaluation evaluate(
            Journey journey,
            List<GeoPoint> routePoints,
            double lat,
            double lng,
            double accuracyMeters,
            OffsetDateTime recordedAt,
            OffsetDateTime now,
            GeoPoint previousPoint,
            OffsetDateTime previousRecordedAt) {

        double distance = minDistanceToRouteMeters(lat, lng, routePoints);

        if (!isQualifying(lat, lng, accuracyMeters, recordedAt, now, previousPoint, previousRecordedAt)) {
            return new DeviationEvaluation(false, distance, journey.getDeviationCount(), false, false);
        }

        if (distance <= hysteresisResetMeters) {
            boolean wasActive = journey.isDeviationActive();
            journey.setDeviationCount(0);
            journey.setDeviationActive(false);
            return new DeviationEvaluation(true, distance, 0, false, wasActive);
        }

        if (distance > deviationThresholdMeters) {
            int nextCount = journey.getDeviationCount() + 1;
            journey.setDeviationCount(nextCount);

            boolean cooldownElapsed = journey.getLastDeviationAlertAt() == null
                    || Duration.between(journey.getLastDeviationAlertAt(), now).getSeconds() >= alertCooldownSeconds;

            if (nextCount >= requiredConsecutiveReadings && !journey.isDeviationActive() && cooldownElapsed) {
                journey.setDeviationActive(true);
                journey.setLastDeviationAlertAt(now);
                return new DeviationEvaluation(true, distance, nextCount, true, false);
            }
            return new DeviationEvaluation(true, distance, nextCount, false, false);
        }

        // Between hysteresis (65m) and threshold (75m): hold current state without incrementing
        return new DeviationEvaluation(true, distance, journey.getDeviationCount(), false, false);
    }

    private boolean isQualifying(
            double lat,
            double lng,
            double accuracyMeters,
            OffsetDateTime recordedAt,
            OffsetDateTime now,
            GeoPoint previousPoint,
            OffsetDateTime previousRecordedAt) {
        if (!Double.isFinite(accuracyMeters) || accuracyMeters <= 0.0 || accuracyMeters > maxAccuracyMeters) {
            return false;
        }
        if (recordedAt == null || now == null) {
            return false;
        }
        long ageSeconds = Duration.between(recordedAt, now).getSeconds();
        if (ageSeconds > maxStalenessSeconds || ageSeconds < -30) {
            return false;
        }
        if (previousPoint != null && previousRecordedAt != null) {
            long dtSeconds = Duration.between(previousRecordedAt, recordedAt).getSeconds();
            if (dtSeconds <= 0) {
                return false; // non-monotonic or duplicate timestamp
            }
            double jumpMeters = DevMockRoutingAdapter.haversineMeters(
                    previousPoint.lat(), previousPoint.lng(), lat, lng);
            if ((jumpMeters / dtSeconds) > MAX_PLAUSIBLE_SPEED_MPS) {
                return false;
            }
        }
        return true;
    }

    public static double minDistanceToRouteMeters(double lat, double lng, List<GeoPoint> routePoints) {
        if (routePoints == null || routePoints.isEmpty()) {
            return 0.0;
        }
        if (routePoints.size() == 1) {
            return DevMockRoutingAdapter.haversineMeters(lat, lng, routePoints.get(0).lat(), routePoints.get(0).lng());
        }
        double minDist = Double.MAX_VALUE;
        for (int i = 0; i < routePoints.size() - 1; i++) {
            double d = pointToSegmentDistanceMeters(lat, lng, routePoints.get(i), routePoints.get(i + 1));
            if (d < minDist) {
                minDist = d;
            }
        }
        return minDist;
    }

    private static double pointToSegmentDistanceMeters(double pLat, double pLng, GeoPoint a, GeoPoint b) {
        double refLat = Math.toRadians((a.lat() + b.lat()) / 2.0);
        double metersPerDegLat = 111_320.0;
        double metersPerDegLng = 111_320.0 * Math.cos(refLat);

        double ax = 0.0;
        double ay = 0.0;
        double bx = (b.lng() - a.lng()) * metersPerDegLng;
        double by = (b.lat() - a.lat()) * metersPerDegLat;
        double px = (pLng - a.lng()) * metersPerDegLng;
        double py = (pLat - a.lat()) * metersPerDegLat;

        double abx = bx - ax;
        double aby = by - ay;
        double lenSq = abx * abx + aby * aby;
        if (lenSq == 0.0) {
            return Math.hypot(px - ax, py - ay);
        }
        double t = Math.max(0.0, Math.min(1.0, ((px - ax) * abx + (py - ay) * aby) / lenSq));
        double projX = ax + t * abx;
        double projY = ay + t * aby;
        return Math.hypot(px - projX, py - projY);
    }
}
