package com.saferoute.auth.dto;

public record OtpDispatchResultDto(
        boolean devMockOtpAdapter,
        String devOtp
) {
}
