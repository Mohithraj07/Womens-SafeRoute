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
 * Development-only mock push notification adapter. Never claims real APNs/FCM delivery.
 */
@Component
@ConditionalOnProperty(name = "saferoute.push.provider", havingValue = "dev-mock", matchIfMissing = true)
public class DevMockPushDeliveryAdapter implements PushDeliveryAdapter {

    private static final Logger log = LoggerFactory.getLogger(DevMockPushDeliveryAdapter.class);
    private final Map<String, PushSendResult> sentByIdempotencyKey = new ConcurrentHashMap<>();

    @Override
    public String providerName() {
        return "dev-mock-push";
    }

    @Override
    public boolean isMock() {
        return true;
    }

    @Override
    public PushSendResult sendSosPush(String deviceToken, String platform, String title, String body, String idempotencyKey) {
        return sentByIdempotencyKey.computeIfAbsent(idempotencyKey, key -> {
            String msgId = "mock-push-" + UUID.randomUUID().toString().substring(0, 8);
            log.info("[DEV MOCK PUSH] Simulated SOS push dispatch (platform={}, idempotencyKey={}, msgId={})",
                    platform, key, msgId);
            return new PushSendResult(
                    SosDeliveryStatus.MOCK_SENT,
                    providerName(),
                    msgId,
                    null,
                    true
            );
        });
    }
}
