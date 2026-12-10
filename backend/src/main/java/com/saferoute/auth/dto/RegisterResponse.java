package com.saferoute.auth.dto;

import com.saferoute.users.entity.AccountStatus;

import java.util.UUID;

public record RegisterResponse(
        UUID userId,
        String email,
        String mobileNumber,
        AccountStatus accountStatus,
        String otpDestination,
        boolean devMockOtpAdapter,
        String devOtp
) {
}
