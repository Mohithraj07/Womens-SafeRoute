package com.saferoute.auth.dto;

import com.saferoute.auth.entity.ClientType;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank(message = "Email or mobile number is required")
        String identifier,

        @NotBlank(message = "Password is required")
        String password,

        ClientType clientType,
        String deviceName,
        String deviceIdentifier
) {
}
