package com.saferoute.routing.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;

public record RouteCalculationRequest(
        @DecimalMin("-90.0") @DecimalMax("90.0") double originLat,
        @DecimalMin("-180.0") @DecimalMax("180.0") double originLng,
        @DecimalMin("-90.0") @DecimalMax("90.0") double destinationLat,
        @DecimalMin("-180.0") @DecimalMax("180.0") double destinationLng,
        @NotBlank String profile,
        Integer maxAlternatives
) {
}
