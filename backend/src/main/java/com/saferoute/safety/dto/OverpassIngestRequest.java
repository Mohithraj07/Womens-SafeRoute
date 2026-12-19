package com.saferoute.safety.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;

public record OverpassIngestRequest(
        @DecimalMin("-90.0") @DecimalMax("90.0") double south,
        @DecimalMin("-180.0") @DecimalMax("180.0") double west,
        @DecimalMin("-90.0") @DecimalMax("90.0") double north,
        @DecimalMin("-180.0") @DecimalMax("180.0") double east
) {
}
