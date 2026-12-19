package com.saferoute.auth.service;

import com.saferoute.auth.entity.OtpPurpose;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Development-only mock OTP adapter.
 * Does NOT deliver real SMS or email messages; logs masked destination only.
 */
@Component
@ConditionalOnProperty(name = "saferoute.sms.provider", havingValue = "dev-mock", matchIfMissing = true)
public class DevMockOtpProvider implements OtpProvider {

    private static final Logger log = LoggerFactory.getLogger(DevMockOtpProvider.class);

    @Override
    public boolean isMockAdapter() {
        return true;
    }

    @Override
    public void sendOtp(String destination, OtpPurpose purpose, String otpCode) {
        log.info("[DEV MOCK OTP ADAPTER] Simulated OTP dispatch for purpose={} destination={}",
                purpose, maskDestination(destination));
    }

    private String maskDestination(String destination) {
        if (destination == null || destination.length() <= 4) {
            return "****";
        }
        return destination.substring(0, 2) + "****" + destination.substring(destination.length() - 2);
    }
}
