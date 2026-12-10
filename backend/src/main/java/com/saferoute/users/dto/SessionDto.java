package com.saferoute.users.dto;

import com.saferoute.auth.entity.DeviceType;

import java.time.OffsetDateTime;
import java.util.UUID;

public record SessionDto(
        UUID sessionId,
        String deviceName,
        DeviceType deviceType,
        OffsetDateTime createdAt,
        OffsetDateTime lastUsedAt,
        OffsetDateTime expiresAt,
        boolean current
) {
}
