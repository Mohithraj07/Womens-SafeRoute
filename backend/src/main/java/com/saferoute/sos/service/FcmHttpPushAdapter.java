package com.saferoute.sos.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.sos.entity.SosDeliveryStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * FCM HTTP push delivery adapter when configured with FCM endpoint and server/bearer key.
 */
@Component
@ConditionalOnProperty(name = "saferoute.push.provider", havingValue = "fcm")
public class FcmHttpPushAdapter implements PushDeliveryAdapter {

    private static final Logger log = LoggerFactory.getLogger(FcmHttpPushAdapter.class);

    private final String fcmUrl;
    private final String fcmServerKey;
    private final long readTimeoutMs;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public FcmHttpPushAdapter(
            ObjectMapper objectMapper,
            @Value("${saferoute.push.fcm-url:}") String fcmUrl,
            @Value("${saferoute.push.fcm-server-key:}") String fcmServerKey,
            @Value("${saferoute.push.connect-timeout-ms:3000}") long connectTimeoutMs,
            @Value("${saferoute.push.read-timeout-ms:5000}") long readTimeoutMs) {
        this.objectMapper = objectMapper;
        this.fcmUrl = fcmUrl == null ? "" : fcmUrl.trim();
        this.fcmServerKey = fcmServerKey == null ? "" : fcmServerKey.trim();
        this.readTimeoutMs = Math.max(500L, readTimeoutMs);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(500L, connectTimeoutMs)))
                .build();
    }

    @Override
    public String providerName() {
        return "fcm-http";
    }

    @Override
    public boolean isMock() {
        return false;
    }

    @Override
    public PushSendResult sendSosPush(String deviceToken, String platform, String title, String body, String idempotencyKey) {
        if (fcmUrl.isBlank() || fcmServerKey.isBlank()) {
            log.warn("FCM push adapter misconfigured (url or key missing); idempotencyKey={}", idempotencyKey);
            return new PushSendResult(SosDeliveryStatus.FAILED, providerName(), null, "FCM_CONFIG_MISSING", false);
        }
        try {
            Map<String, Object> notification = new LinkedHashMap<>();
            notification.put("title", title);
            notification.put("body", body);

            Map<String, Object> message = new LinkedHashMap<>();
            message.put("token", deviceToken);
            message.put("notification", notification);
            message.put("data", Map.of("platform", platform, "idempotencyKey", idempotencyKey, "type", "SOS"));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(fcmUrl))
                    .timeout(Duration.ofMillis(readTimeoutMs))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + fcmServerKey)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(Map.of("message", message))))
                    .build();

            HttpResponse<String> resp = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                String msgId = extractMessageId(resp.body());
                return new PushSendResult(SosDeliveryStatus.SENT, providerName(), msgId, null, false);
            }
            return new PushSendResult(SosDeliveryStatus.FAILED, providerName(), null,
                    "HTTP_" + resp.statusCode(), false);
        } catch (HttpConnectTimeoutException | ConnectException ex) {
            return new PushSendResult(SosDeliveryStatus.FAILED, providerName(), null, "FCM_CONNECT_FAILED", false);
        } catch (HttpTimeoutException ex) {
            return new PushSendResult(SosDeliveryStatus.DISPATCH_STATUS_UNKNOWN, providerName(), null, "FCM_TIMEOUT", false);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new PushSendResult(SosDeliveryStatus.DISPATCH_STATUS_UNKNOWN, providerName(), null, "FCM_INTERRUPTED", false);
        } catch (Exception ex) {
            log.warn("FCM push dispatch error (idempotencyKey={}): {}", idempotencyKey, ex.getClass().getSimpleName());
            return new PushSendResult(SosDeliveryStatus.FAILED, providerName(), null, "FCM_DISPATCH_ERROR", false);
        }
    }

    private String extractMessageId(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(responseBody);
            if (node.hasNonNull("name")) {
                return node.get("name").asText();
            }
            if (node.hasNonNull("messageId")) {
                return node.get("messageId").asText();
            }
        } catch (Exception ignored) {
            // Non-JSON response
        }
        return null;
    }
}
