package com.saferoute.notifications.service;

import com.saferoute.auth.entity.OtpPurpose;
import com.saferoute.auth.service.OtpProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Production OtpProvider delegating to the configured SmsGatewayAdapter.
 */
@Component
@ConditionalOnProperty(name = "saferoute.sms.provider", havingValue = "http")
public class HttpOtpProvider implements OtpProvider {

    private final SmsGatewayAdapter smsGatewayAdapter;

    public HttpOtpProvider(SmsGatewayAdapter smsGatewayAdapter) {
        this.smsGatewayAdapter = smsGatewayAdapter;
    }

    @Override
    public boolean isMockAdapter() {
        return false;
    }

    @Override
    public void sendOtp(String destination, OtpPurpose purpose, String otpCode) {
        SmsGatewayAdapter.SmsSendResult result = smsGatewayAdapter.sendOtp(destination, otpCode, UUID.randomUUID());
        if (result.outcomeType() == SmsGatewayAdapter.OutcomeType.PERMANENT_REJECTION
                || result.outcomeType() == SmsGatewayAdapter.OutcomeType.DEFINITE_NON_ACCEPTANCE) {
            throw new IllegalStateException("SMS provider rejected OTP dispatch: " + result.responseCode());
        }
    }
}
