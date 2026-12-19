package com.saferoute.sos.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record UserPushTokenDto(
        UUID id,
        String devicePlatform,
        String tokenMasked,
        boolean active,
        OffsetDateTime createdAt
) {
}
