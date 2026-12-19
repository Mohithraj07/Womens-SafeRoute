package com.saferoute.safety.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateObservationRequest(
        @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
        @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude,
        @Size(max = 150) String areaName,
        @DecimalMin("0.0") @DecimalMax("100.0") Double lightingScore,
        @DecimalMin("0.0") @DecimalMax("100.0") Double cctvScore,
        boolean policeVerified,
        boolean policeOperational24x7,
        boolean policePublicAccessible,
        @DecimalMin("0.0") Double policeDistanceMeters,
        boolean hospitalVerified,
        boolean hospitalOperational24x7,
        boolean hospitalPublicAccessible,
        @DecimalMin("0.0") Double hospitalDistanceMeters,
        @DecimalMin("0.0") @DecimalMax("100.0") Double publicActivityScore,
        boolean seriousHazard,
        @Size(max = 500) String hazardDescription,
        @Size(max = 500) String evidenceNote,
        @Size(max = 500) String evidenceUrl,
        @Min(1) @Max(180) Integer ttlDays
) {
}
