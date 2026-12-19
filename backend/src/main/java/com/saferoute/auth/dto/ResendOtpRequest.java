package com.saferoute.auth.dto;

import com.saferoute.auth.entity.OtpPurpose;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record ResendOtpRequest(
        @NotBlank(message = "Destination is required")
        String destination,

        @NotNull(message = "OTP purpose is required")
        OtpPurpose purpose
) {
}
