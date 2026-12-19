package com.saferoute.safety.service;

import com.saferoute.common.exception.ServiceUnavailableException;
import com.saferoute.routing.dto.RouteCandidate;
import com.saferoute.safety.dto.FacilitySignal;
import com.saferoute.safety.dto.ScoredRouteDto;
import com.saferoute.safety.dto.SegmentSafetyInput;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Deterministic route scoring and safety-factor calculator.
 * Approved route weights: Safety 45%, Time 35%, Distance 20%.
 * Approved safety-factor weights: Street lighting 35%, CCTV 10%, Police 20%, Hospitals 20%, Public activity 15%.
 */
@Service
public class SafetyScoreCalculator {

    public static final double WEIGHT_SAFETY = 0.45;
    public static final double WEIGHT_TIME = 0.35;
    public static final double WEIGHT_DISTANCE = 0.20;

    public static final double FACTOR_WEIGHT_LIGHTING = 0.35;
    public static final double FACTOR_WEIGHT_CCTV = 0.10;
    public static final double FACTOR_WEIGHT_POLICE = 0.20;
    public static final double FACTOR_WEIGHT_HOSPITAL = 0.20;
    public static final double FACTOR_WEIGHT_PUBLIC_ACTIVITY = 0.15;

    public static final double SAFETY_BASELINE = 50.0;
    public static final double FACILITY_MAX_DISTANCE_METERS = 500.0;
    public static final double FACILITY_FULL_CREDIT_METERS = 150.0;
    public static final String SAFETY_DISCLAIMER =
            "Estimated comparative safety score based on available indicators; not a guarantee of personal safety.";

    public static final String INSUFFICIENT_SAFETY_DISCLAIMER =
            "INSUFFICIENT SAFETY DATA (confidence 0.0): Route ranked by travel time and distance only using neutral 50.0 safety baseline; not verified safe.";

    public record RouteSafetyEvaluation(
            double rawSafetyScore,
            double confidenceScore,
            boolean seriousHazardPresent,
            List<String> missingDataIndicators
    ) {
    }

    public List<ScoredRouteDto> scoreAndRank(
            List<RouteCandidate> candidates,
            List<List<SegmentSafetyInput>> perCandidateSegments) {
        if (candidates == null || candidates.isEmpty()) {
            throw new ServiceUnavailableException("No route candidates available");
        }
        if (perCandidateSegments != null && perCandidateSegments.size() != candidates.size()) {
            throw new IllegalArgumentException("Segment inputs must match candidate count");
        }

        // Filter valid candidates (reject missing, NaN, or non-positive cost metrics)
        List<Integer> validIndices = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            RouteCandidate c = candidates.get(i);
            if (c != null
                    && Double.isFinite(c.distanceMeters()) && c.distanceMeters() > 0.0
                    && Double.isFinite(c.durationSeconds()) && c.durationSeconds() > 0.0) {
                validIndices.add(i);
            }
        }
        if (validIndices.isEmpty()) {
            throw new ServiceUnavailableException("No valid route candidates available");
        }

        double minTime = validIndices.stream()
                .mapToDouble(idx -> candidates.get(idx).durationSeconds()).min().orElse(0.0);
        double maxTime = validIndices.stream()
                .mapToDouble(idx -> candidates.get(idx).durationSeconds()).max().orElse(0.0);
        double minDist = validIndices.stream()
                .mapToDouble(idx -> candidates.get(idx).distanceMeters()).min().orElse(0.0);
        double maxDist = validIndices.stream()
                .mapToDouble(idx -> candidates.get(idx).distanceMeters()).max().orElse(0.0);

        List<RouteSafetyEvaluation> evaluations = new ArrayList<>(validIndices.size());
        boolean anyNonHazardous = false;
        for (int idx : validIndices) {
            List<SegmentSafetyInput> segs = (perCandidateSegments != null && perCandidateSegments.get(idx) != null
                    && !perCandidateSegments.get(idx).isEmpty())
                    ? perCandidateSegments.get(idx)
                    : List.of(SegmentSafetyInput.allUnknown(candidates.get(idx).distanceMeters()));
            RouteSafetyEvaluation eval = evaluateSegments(segs);
            evaluations.add(eval);
            if (!eval.seriousHazardPresent()) {
                anyNonHazardous = true;
            }
        }

        List<ScoredRouteDto> scored = new ArrayList<>(validIndices.size());
        for (int pos = 0; pos < validIndices.size(); pos++) {
            int idx = validIndices.get(pos);
            RouteCandidate c = candidates.get(idx);
            RouteSafetyEvaluation eval = evaluations.get(pos);

            double timeScore = normalizeInverseCost(c.durationSeconds(), minTime, maxTime);
            double distScore = normalizeInverseCost(c.distanceMeters(), minDist, maxDist);
            double safetyScore = eval.rawSafetyScore();
            double balanced = round2(
                    (WEIGHT_SAFETY * safetyScore)
                            + (WEIGHT_TIME * timeScore)
                            + (WEIGHT_DISTANCE * distScore)
            );

            boolean hazardWarning = eval.seriousHazardPresent();
            boolean hazardExcluded = eval.seriousHazardPresent() && anyNonHazardous;

            scored.add(new ScoredRouteDto(
                    idx,
                    c.providerName(),
                    c.profile(),
                    c.distanceMeters(),
                    c.durationSeconds(),
                    c.geometryGeoJson(),
                    safetyScore,
                    timeScore,
                    distScore,
                    balanced,
                    eval.confidenceScore(),
                    hazardWarning,
                    hazardExcluded,
                    eval.missingDataIndicators(),
                    eval.confidenceScore() <= 0.0 ? INSUFFICIENT_SAFETY_DISCLAIMER : SAFETY_DISCLAIMER
            ));
        }

        // Deterministic ranking: non-excluded first, then balanced desc, safety desc, confidence desc, duration asc, distance asc, index asc
        scored.sort(Comparator
                .comparing(ScoredRouteDto::hazardExcluded)
                .thenComparing(ScoredRouteDto::balancedScore, Comparator.reverseOrder())
                .thenComparing(ScoredRouteDto::rawSafetyScore, Comparator.reverseOrder())
                .thenComparing(ScoredRouteDto::confidenceScore, Comparator.reverseOrder())
                .thenComparing(ScoredRouteDto::durationSeconds)
                .thenComparing(ScoredRouteDto::distanceMeters)
                .thenComparingInt(ScoredRouteDto::candidateIndex));

        return scored;
    }

    public RouteSafetyEvaluation evaluateSegments(List<SegmentSafetyInput> segments) {
        double totalLength = 0.0;
        double weightedSafetySum = 0.0;
        double weightedConfidenceSum = 0.0;
        boolean seriousHazard = false;
        Set<String> missingIndicators = new LinkedHashSet<>();

        for (SegmentSafetyInput seg : segments) {
            double len = (Double.isFinite(seg.lengthMeters()) && seg.lengthMeters() > 0.0) ? seg.lengthMeters() : 1.0;
            totalLength += len;

            double factorSum = 0.0;
            double knownWeight = 0.0;

            if (seg.lightingFresh() && seg.lightingFactor() != null && Double.isFinite(seg.lightingFactor())) {
                factorSum += FACTOR_WEIGHT_LIGHTING * clamp(seg.lightingFactor(), -1.0, 1.0);
                knownWeight += FACTOR_WEIGHT_LIGHTING;
            } else {
                missingIndicators.add("STREET_LIGHTING_UNKNOWN");
            }

            if (seg.cctvFresh() && seg.cctvFactor() != null && Double.isFinite(seg.cctvFactor())) {
                factorSum += FACTOR_WEIGHT_CCTV * clamp(seg.cctvFactor(), -1.0, 1.0);
                knownWeight += FACTOR_WEIGHT_CCTV;
            } else {
                missingIndicators.add("CCTV_COVERAGE_UNKNOWN");
            }

            FacilityEvaluation policeEval = evaluateFacility(seg.policeSignal(), "POLICE_DATA_UNKNOWN");
            if (policeEval.known()) {
                factorSum += FACTOR_WEIGHT_POLICE * policeEval.score();
                knownWeight += FACTOR_WEIGHT_POLICE;
            } else {
                missingIndicators.add(policeEval.missingIndicator());
            }

            FacilityEvaluation hospitalEval = evaluateFacility(seg.hospitalSignal(), "HOSPITAL_DATA_UNKNOWN");
            if (hospitalEval.known()) {
                factorSum += FACTOR_WEIGHT_HOSPITAL * hospitalEval.score();
                knownWeight += FACTOR_WEIGHT_HOSPITAL;
            } else {
                missingIndicators.add(hospitalEval.missingIndicator());
            }

            if (seg.publicActivityFresh() && seg.publicActivityFactor() != null && Double.isFinite(seg.publicActivityFactor())) {
                factorSum += FACTOR_WEIGHT_PUBLIC_ACTIVITY * clamp(seg.publicActivityFactor(), -1.0, 1.0);
                knownWeight += FACTOR_WEIGHT_PUBLIC_ACTIVITY;
            } else {
                missingIndicators.add("PUBLIC_ACTIVITY_UNKNOWN");
            }

            if (seg.seriousHazard()) {
                seriousHazard = true;
            }

            double segmentSafety = clamp(SAFETY_BASELINE + (50.0 * factorSum), 0.0, 100.0);
            weightedSafetySum += len * segmentSafety;
            weightedConfidenceSum += len * clamp(knownWeight, 0.0, 1.0);
        }

        double rawSafety = round2(clamp(weightedSafetySum / totalLength, 0.0, 100.0));
        double confidence = round2(clamp(weightedConfidenceSum / totalLength, 0.0, 1.0));
        return new RouteSafetyEvaluation(rawSafety, confidence, seriousHazard, List.copyOf(missingIndicators));
    }

    private record FacilityEvaluation(boolean known, double score, String missingIndicator) {}

    private FacilityEvaluation evaluateFacility(FacilitySignal signal, String missingKey) {
        if (signal == null || !signal.fresh() || !signal.verified()) {
            return new FacilityEvaluation(false, 0.0, missingKey);
        }
        if (!signal.operationalAtTravelTime() || !signal.publiclyAccessible()
                || signal.distanceMeters() == null || !Double.isFinite(signal.distanceMeters())
                || signal.distanceMeters() < 0.0) {
            return new FacilityEvaluation(true, 0.0, null);
        }
        double d = signal.distanceMeters();
        if (d > FACILITY_MAX_DISTANCE_METERS) {
            return new FacilityEvaluation(true, 0.0, null);
        }
        double score = clamp(
                1.0 - (Math.max(0.0, d - FACILITY_FULL_CREDIT_METERS)
                        / (FACILITY_MAX_DISTANCE_METERS - FACILITY_FULL_CREDIT_METERS)),
                0.0,
                1.0
        );
        return new FacilityEvaluation(true, score, null);
    }

    public static double normalizeInverseCost(double value, double min, double max) {
        if (Double.compare(min, max) == 0) {
            return 100.0;
        }
        double normalized = 100.0 * (1.0 - ((value - min) / (max - min)));
        return round2(clamp(normalized, 0.0, 100.0));
    }

    public static double clamp(double val, double min, double max) {
        return Math.max(min, Math.min(max, val));
    }

    public static double round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}
