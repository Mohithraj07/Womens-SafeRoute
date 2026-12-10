package com.saferoute.auth.dto;

import com.saferoute.users.dto.UserProfileDto;

public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresInSeconds,
        String refreshToken,
        UserProfileDto user
) {
}
