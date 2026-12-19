package com.saferoute.safety.dto;

import com.saferoute.safety.entity.VerificationStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ReviewObservationRequest(
        @NotNull VerificationStatus decision,
        @Size(max = 500) String reviewNote
) {
}
