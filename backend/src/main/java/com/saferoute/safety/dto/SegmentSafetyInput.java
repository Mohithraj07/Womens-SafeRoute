package com.saferoute.safety.dto;

public record SegmentSafetyInput(
        double lengthMeters,
        Double lightingFactor,       // [-1, 1] or null if missing/stale
        boolean lightingFresh,
        Double cctvFactor,           // [-1, 1] or null if missing/stale
        boolean cctvFresh,
        FacilitySignal policeSignal,
        FacilitySignal hospitalSignal,
        Double publicActivityFactor, // [-1, 1] or null if missing/stale
        boolean publicActivityFresh,
        boolean seriousHazard,
        String hazardDescription
) {
    public static SegmentSafetyInput allUnknown(double lengthMeters) {
        return new SegmentSafetyInput(
                lengthMeters,
                null, false,
                null, false,
                FacilitySignal.unknown(),
                FacilitySignal.unknown(),
                null, false,
                false, null
        );
    }
}
