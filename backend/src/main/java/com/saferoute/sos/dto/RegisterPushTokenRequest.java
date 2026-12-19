package com.saferoute.sos.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterPushTokenRequest(
        @NotBlank(message = "platform is required")
        @Size(max = 20, message = "platform must not exceed 20 characters")
        String platform,

        @NotBlank(message = "token is required")
        @Size(max = 512, message = "token must not exceed 512 characters")
        String token
) {
}
