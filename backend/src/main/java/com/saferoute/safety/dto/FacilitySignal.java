package com.saferoute.safety.dto;

import java.time.OffsetDateTime;

public record FacilitySignal(
        boolean verified,
        boolean operationalAtTravelTime,
        boolean publiclyAccessible,
        Double distanceMeters,
        boolean fresh
) {
    public static FacilitySignal unknown() {
        return new FacilitySignal(false, false, false, null, false);
    }
}
