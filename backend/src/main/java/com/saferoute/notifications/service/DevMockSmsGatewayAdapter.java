package com.saferoute.notifications.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Development-only mock SMS adapter. Never logs OTPs and never claims real carrier delivery.
 */
@Component
@ConditionalOnProperty(name = "saferoute.sms.provider", havingValue = "dev-mock", matchIfMissing = true)
public class DevMockSmsGatewayAdapter implements SmsGatewayAdapter {

    private static final Logger log = LoggerFactory.getLogger(DevMockSmsGatewayAdapter.class);
    private final Map<UUID, SmsSendResult> acceptedByIdempotencyKey = new ConcurrentHashMap<>();

    @Override
    public String providerName() {
        return "dev-mock-sms";
    }

    @Override
    public boolean supportsIdempotency() {
        return true;
    }

    @Override
    public SmsSendResult sendOtp(String normalizedPhone, String otp, UUID dispatchIdempotencyKey) {
        return simulateDispatch(dispatchIdempotencyKey, "OTP");
    }

    @Override
    public SmsSendResult sendMessage(String normalizedPhone, String message, UUID dispatchIdempotencyKey) {
        return simulateDispatch(dispatchIdempotencyKey, "SOS");
    }

    private SmsSendResult simulateDispatch(UUID dispatchIdempotencyKey, String kind) {
        return acceptedByIdempotencyKey.computeIfAbsent(dispatchIdempotencyKey, key -> {
            String msgId = "mock-msg-" + key.toString().substring(0, 8);
            log.info("DevMockSmsGatewayAdapter simulated {} dispatch (idempotencyKey={}, msgId={})", kind, key, msgId);
            return new SmsSendResult(
                    OutcomeType.DEFINITE_ACCEPTANCE,
                    TransportStage.PROVIDER_RESPONDED,
                    providerName(),
                    msgId,
                    202,
                    "MOCK_ACCEPTED"
            );
        });
    }

    @Override
    public SmsSendResult queryStatus(UUID dispatchIdempotencyKey) {
        SmsSendResult existing = acceptedByIdempotencyKey.get(dispatchIdempotencyKey);
        if (existing != null) {
            return existing;
        }
        return new SmsSendResult(
                OutcomeType.AMBIGUOUS,
                TransportStage.PROVIDER_RESPONDED,
                providerName(),
                null,
                404,
                "NOT_FOUND"
        );
    }
}
