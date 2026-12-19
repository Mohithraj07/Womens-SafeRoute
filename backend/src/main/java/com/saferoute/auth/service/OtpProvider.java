package com.saferoute.auth.service;

import com.saferoute.auth.entity.OtpPurpose;

public interface OtpProvider {
    boolean isMockAdapter();
    void sendOtp(String destination, OtpPurpose purpose, String otpCode);
}
