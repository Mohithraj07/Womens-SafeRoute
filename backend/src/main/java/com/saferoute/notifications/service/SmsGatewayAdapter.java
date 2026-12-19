package com.saferoute.notifications.service;

import java.util.UUID;

public interface SmsGatewayAdapter {

    enum TransportStage {
        PRE_CONNECT_NOT_SENT,
        IN_FLIGHT_OR_POST_TRANSMIT,
        PROVIDER_RESPONDED
    }

    enum OutcomeType {
        DEFINITE_ACCEPTANCE,
        DEFINITE_NON_ACCEPTANCE,
        PERMANENT_REJECTION,
        AMBIGUOUS
    }

    record SmsSendResult(
            OutcomeType outcomeType,
            TransportStage transportStage,
            String providerName,
            String providerMessageId,
            Integer httpStatus,
            String responseCode
    ) {
    }

    String providerName();

    boolean supportsIdempotency();

    SmsSendResult sendOtp(String normalizedPhone, String otp, UUID dispatchIdempotencyKey);

    default SmsSendResult sendMessage(String normalizedPhone, String message, UUID dispatchIdempotencyKey) {
        return sendOtp(normalizedPhone, message, dispatchIdempotencyKey);
    }

    SmsSendResult queryStatus(UUID dispatchIdempotencyKey);
}
