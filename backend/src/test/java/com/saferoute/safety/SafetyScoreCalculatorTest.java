package com.saferoute.safety;

import com.saferoute.common.exception.ServiceUnavailableException;
import com.saferoute.routing.dto.RouteCandidate;
import com.saferoute.safety.dto.FacilitySignal;
import com.saferoute.safety.dto.ScoredRouteDto;
import com.saferoute.safety.dto.SegmentSafetyInput;
import com.saferoute.safety.service.SafetyScoreCalculator;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SafetyScoreCalculatorTest {

    private final SafetyScoreCalculator calculator = new SafetyScoreCalculator();

    @Test
    void singleRouteWithUnknownSafetyRetainsNeutral50BaselineAnd100CostScores() {
        RouteCandidate candidate = new RouteCandidate("dev-mock", "foot", 3000, 600, "{}", List.of());
        List<ScoredRouteDto> results = calculator.scoreAndRank(
                List.of(candidate),
                List.of(List.of(SegmentSafetyInput.allUnknown(3000)))
        );

        assertEquals(1, results.size());
        ScoredRouteDto r = results.get(0);
        assertEquals(50.00, r.rawSafetyScore());
        assertEquals(100.00, r.normalizedTimeScore());
        assertEquals(100.00, r.normalizedDistanceScore());
        assertEquals(77.50, r.balancedScore());
        assertEquals(0.00, r.confidenceScore());
        assertFalse(r.missingDataIndicators().isEmpty());
        assertEquals(SafetyScoreCalculator.INSUFFICIENT_SAFETY_DISCLAIMER, r.safetyDisclaimer());
    }

    @Test
    void saferRouteIsRewardedWithoutMinMaxStretchingSafety() {
        RouteCandidate c1 = new RouteCandidate("dev-mock", "foot", 3000, 600, "{}", List.of());
        RouteCandidate c2 = new RouteCandidate("dev-mock", "foot", 3000, 600, "{}", List.of());

        SegmentSafetyInput safer = new SegmentSafetyInput(
                3000,
                1.0, true,
                1.0, true,
                new FacilitySignal(true, true, true, 100.0, true),
                new FacilitySignal(true, true, true, 100.0, true),
                1.0, true,
                false, null
        );
        SegmentSafetyInput riskier = new SegmentSafetyInput(
                3000,
                -1.0, true,
                null, false,
                FacilitySignal.unknown(),
                FacilitySignal.unknown(),
                -1.0, true,
                false, null
        );

        List<ScoredRouteDto> results = calculator.scoreAndRank(List.of(c1, c2), List.of(List.of(safer), List.of(riskier)));
        assertEquals(0, results.get(0).candidateIndex());
        assertEquals(100.00, results.get(0).rawSafetyScore());
        assertEquals(1.00, results.get(0).confidenceScore());
        assertEquals(100.00, results.get(0).balancedScore());
        assertEquals(SafetyScoreCalculator.SAFETY_DISCLAIMER, results.get(0).safetyDisclaimer());

        assertEquals(1, results.get(1).candidateIndex());
        // 50 + 50 * (0.35*(-1) + 0.15*(-1)) = 25.00
        assertEquals(25.00, results.get(1).rawSafetyScore());
        assertEquals(0.50, results.get(1).confidenceScore());
    }

    @Test
    void closedOrUnverifiedFacilitiesProvideZeroPositiveScore() {
        SegmentSafetyInput closedHospital = new SegmentSafetyInput(
                1000,
                null, false,
                null, false,
                new FacilitySignal(false, true, true, 50.0, true), // unverified
                new FacilitySignal(true, false, true, 50.0, true), // closed at travel time
                null, false,
                false, null
        );
        RouteCandidate c = new RouteCandidate("dev-mock", "foot", 1000, 300, "{}", List.of());
        ScoredRouteDto r = calculator.scoreAndRank(List.of(c), List.of(List.of(closedHospital))).get(0);
        assertEquals(50.00, r.rawSafetyScore());
    }

    @Test
    void seriousCredibleHazardExcludesRouteWhenSafeAlternativeExists() {
        RouteCandidate fastHazardous = new RouteCandidate("dev-mock", "foot", 1000, 200, "{}", List.of());
        RouteCandidate slowerClean = new RouteCandidate("dev-mock", "foot", 2000, 400, "{}", List.of());

        SegmentSafetyInput hazardSeg = new SegmentSafetyInput(
                1000, 1.0, true, 1.0, true,
                FacilitySignal.unknown(), FacilitySignal.unknown(),
                1.0, true, true, "Severe flooding / verified incident");

        List<ScoredRouteDto> results = calculator.scoreAndRank(
                List.of(fastHazardous, slowerClean),
                List.of(List.of(hazardSeg), List.of(SegmentSafetyInput.allUnknown(2000)))
        );

        assertEquals(1, results.get(0).candidateIndex());
        assertFalse(results.get(0).hazardExcluded());

        assertEquals(0, results.get(1).candidateIndex());
        assertTrue(results.get(1).hazardWarningRequired());
        assertTrue(results.get(1).hazardExcluded());
    }

    @Test
    void rejectsInvalidNonPositiveCostCandidates() {
        RouteCandidate invalid = new RouteCandidate("dev-mock", "foot", 0, -10, "{}", List.of());
        assertThrows(ServiceUnavailableException.class,
                () -> calculator.scoreAndRank(List.of(invalid), null));
    }
}
