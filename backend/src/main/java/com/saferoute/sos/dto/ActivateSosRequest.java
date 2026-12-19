package com.saferoute.sos.dto;

import jakarta.validation.constraints.Size;

import java.util.UUID;

public record ActivateSosRequest(
        UUID journeyId,
        @Size(max = 32, message = "triggerSource must not exceed 32 characters")
        String triggerSource,
        Double latitude,
        Double longitude,
        Double accuracyMeters,
        @Size(max = 500, message = "note must not exceed 500 characters")
        String note
) {
}
