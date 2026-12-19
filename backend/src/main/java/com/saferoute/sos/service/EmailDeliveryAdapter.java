package com.saferoute.sos.service;

import com.saferoute.sos.entity.SosDeliveryStatus;

public interface EmailDeliveryAdapter {

    record EmailSendResult(
            SosDeliveryStatus status,
            String providerName,
            String providerMessageId,
            String sanitizedErrorCode,
            boolean mock
    ) {
    }

    String providerName();

    boolean isMock();

    EmailSendResult sendSosEmail(String recipientEmail, String subject, String body, String idempotencyKey);
}
