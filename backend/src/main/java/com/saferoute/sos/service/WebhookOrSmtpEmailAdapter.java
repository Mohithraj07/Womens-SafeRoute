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
 * Webhook-based email delivery adapter for production/staging SMTP-relay or transactional email APIs.
 */
@Component
@ConditionalOnProperty(name = "saferoute.email.provider", havingValue = "webhook")
public class WebhookOrSmtpEmailAdapter implements EmailDeliveryAdapter {

    private static final Logger log = LoggerFactory.getLogger(WebhookOrSmtpEmailAdapter.class);

    private final String webhookUrl;
    private final String authToken;
    private final String fromAddress;
    private final long readTimeoutMs;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public WebhookOrSmtpEmailAdapter(
            ObjectMapper objectMapper,
            @Value("${saferoute.email.webhook-url:}") String webhookUrl,
            @Value("${saferoute.email.auth-token:}") String authToken,
            @Value("${saferoute.email.from-address:alerts@saferoute.local}") String fromAddress,
            @Value("${saferoute.email.connect-timeout-ms:3000}") long connectTimeoutMs,
            @Value("${saferoute.email.read-timeout-ms:5000}") long readTimeoutMs) {
        this.objectMapper = objectMapper;
        this.webhookUrl = webhookUrl == null ? "" : webhookUrl.trim();
        this.authToken = authToken == null ? "" : authToken.trim();
        this.fromAddress = fromAddress == null ? "alerts@saferoute.local" : fromAddress.trim();
        this.readTimeoutMs = Math.max(500L, readTimeoutMs);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(500L, connectTimeoutMs)))
                .build();
    }

    @Override
    public String providerName() {
        return "webhook-email";
    }

    @Override
    public boolean isMock() {
        return false;
    }

    @Override
    public EmailSendResult sendSosEmail(String recipientEmail, String subject, String body, String idempotencyKey) {
        if (webhookUrl.isBlank()) {
            log.warn("Email webhook URL is not configured (idempotencyKey={})", idempotencyKey);
            return new EmailSendResult(SosDeliveryStatus.FAILED, providerName(), null, "EMAIL_CONFIG_MISSING", false);
        }
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("from", fromAddress);
            payload.put("to", recipientEmail);
            payload.put("subject", subject);
            payload.put("body", body);
            payload.put("idempotencyKey", idempotencyKey);

            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(webhookUrl))
                    .timeout(Duration.ofMillis(readTimeoutMs))
                    .header("Content-Type", "application/json")
                    .header("Idempotency-Key", idempotencyKey)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)));
            if (!authToken.isBlank()) {
                reqBuilder.header("Authorization", "Bearer " + authToken);
            }

            HttpResponse<String> resp = httpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                String msgId = extractMessageId(resp.body());
                return new EmailSendResult(SosDeliveryStatus.SENT, providerName(), msgId, null, false);
            }
            return new EmailSendResult(SosDeliveryStatus.FAILED, providerName(), null,
                    "HTTP_" + resp.statusCode(), false);
        } catch (HttpConnectTimeoutException | ConnectException ex) {
            return new EmailSendResult(SosDeliveryStatus.FAILED, providerName(), null, "EMAIL_CONNECT_FAILED", false);
        } catch (HttpTimeoutException ex) {
            return new EmailSendResult(SosDeliveryStatus.DISPATCH_STATUS_UNKNOWN, providerName(), null, "EMAIL_TIMEOUT", false);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new EmailSendResult(SosDeliveryStatus.DISPATCH_STATUS_UNKNOWN, providerName(), null, "EMAIL_INTERRUPTED", false);
        } catch (Exception ex) {
            log.warn("Email webhook dispatch error (idempotencyKey={}): {}", idempotencyKey, ex.getClass().getSimpleName());
            return new EmailSendResult(SosDeliveryStatus.FAILED, providerName(), null, "EMAIL_DISPATCH_ERROR", false);
        }
    }

    private String extractMessageId(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(responseBody);
            if (node.hasNonNull("messageId")) {
                return node.get("messageId").asText();
            }
            if (node.hasNonNull("id")) {
                return node.get("id").asText();
            }
        } catch (Exception ignored) {
            // Non-JSON response body
        }
        return null;
    }
}
