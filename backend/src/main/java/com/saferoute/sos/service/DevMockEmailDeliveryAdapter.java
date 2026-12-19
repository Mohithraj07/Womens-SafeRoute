package com.saferoute.sos.service;

import com.saferoute.sos.entity.SosDeliveryStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Development-only mock email adapter. Never claims real email delivery.
 */
@Component
@ConditionalOnProperty(name = "saferoute.email.provider", havingValue = "dev-mock", matchIfMissing = true)
public class DevMockEmailDeliveryAdapter implements EmailDeliveryAdapter {

    private static final Logger log = LoggerFactory.getLogger(DevMockEmailDeliveryAdapter.class);
    private final Map<String, EmailSendResult> sentByIdempotencyKey = new ConcurrentHashMap<>();

    @Override
    public String providerName() {
        return "dev-mock-email";
    }

    @Override
    public boolean isMock() {
        return true;
    }

    @Override
    public EmailSendResult sendSosEmail(String recipientEmail, String subject, String body, String idempotencyKey) {
        return sentByIdempotencyKey.computeIfAbsent(idempotencyKey, key -> {
            String msgId = "mock-email-" + UUID.randomUUID().toString().substring(0, 8);
            log.info("[DEV MOCK EMAIL] Simulated SOS email dispatch (idempotencyKey={}, msgId={})", key, msgId);
            return new EmailSendResult(
                    SosDeliveryStatus.MOCK_SENT,
                    providerName(),
                    msgId,
                    null,
                    true
            );
        });
    }
}
