package com.saferoute.users.dto;

import com.saferoute.users.entity.AccountStatus;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record UserProfileDto(
        UUID id,
        String fullName,
        String email,
        String mobileNumber,
        AccountStatus accountStatus,
        boolean emailVerified,
        boolean mobileVerified,
        List<String> roles,
        OffsetDateTime createdAt,
        OffsetDateTime lastLoginAt
) {
}
