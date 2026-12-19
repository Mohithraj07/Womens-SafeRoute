package com.saferoute.sos.service;

import com.saferoute.sos.entity.SosDeliveryStatus;

public interface PushDeliveryAdapter {

    record PushSendResult(
            SosDeliveryStatus status,
            String providerName,
            String providerMessageId,
            String sanitizedErrorCode,
            boolean mock
    ) {
    }

    String providerName();

    boolean isMock();

    PushSendResult sendSosPush(String deviceToken, String platform, String title, String body, String idempotencyKey);
}
