package com.saferoute.notifications.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.UUID;

/**
 * Provider-neutral HTTP SMS gateway adapter with India TRAI/DLT metadata support,
 * idempotency headers, status reconciliation, and strict PII/OTP log redaction.
 */
@Component
@ConditionalOnProperty(name = "saferoute.sms.provider", havingValue = "http")
public class HttpSmsGatewayAdapter implements SmsGatewayAdapter {

    private static final Logger log = LoggerFactory.getLogger(HttpSmsGatewayAdapter.class);

    private final String providerName;
    private final String apiUrl;
    private final String statusUrlBase;
    private final String authToken;
    private final String senderId;
    private final String dltEntityId;
    private final String dltTemplateId;
    private final String messageTemplate;
    private final boolean idempotencySupported;
    private final long readTimeoutMs;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public HttpSmsGatewayAdapter(
            ObjectMapper objectMapper,
            @Value("${saferoute.sms.provider-name:http-sms}") String providerName,
            @Value("${saferoute.sms.api-url:}") String apiUrl,
            @Value("${saferoute.sms.status-url-base:}") String statusUrlBase,
            @Value("${saferoute.sms.auth-token:}") String authToken,
            @Value("${saferoute.sms.sender-id:}") String senderId,
            @Value("${saferoute.sms.dlt-entity-id:}") String dltEntityId,
            @Value("${saferoute.sms.dlt-template-id:}") String dltTemplateId,
            @Value("${saferoute.sms.message-template:Your SafeRoute verification code is {{otp}}. Valid for 5 minutes.}") String messageTemplate,
            @Value("${saferoute.sms.supports-idempotency:true}") boolean idempotencySupported,
            @Value("${saferoute.sms.connect-timeout-ms:3000}") long connectTimeoutMs,
            @Value("${saferoute.sms.read-timeout-ms:5000}") long readTimeoutMs) {
        this.objectMapper = objectMapper;
        this.providerName = providerName;
        this.apiUrl = apiUrl == null ? "" : apiUrl.trim();
        this.statusUrlBase = statusUrlBase == null ? "" : statusUrlBase.trim();
        this.authToken = authToken == null ? "" : authToken.trim();
        this.senderId = senderId == null ? "" : senderId.trim();
        this.dltEntityId = dltEntityId == null ? "" : dltEntityId.trim();
        this.dltTemplateId = dltTemplateId == null ? "" : dltTemplateId.trim();
        this.messageTemplate = messageTemplate;
        this.idempotencySupported = idempotencySupported;
        this.readTimeoutMs = Math.max(500L, readTimeoutMs);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(500L, connectTimeoutMs)))
                .build();
    }

    @Override
    public String providerName() {
        return providerName;
    }

    @Override
    public boolean supportsIdempotency() {
        return idempotencySupported;
    }

    @Override
    public SmsSendResult sendOtp(String normalizedPhone, String otp, UUID dispatchIdempotencyKey) {
        return sendPayload(normalizedPhone, renderMessage(otp), dispatchIdempotencyKey, true);
    }

    @Override
    public SmsSendResult sendMessage(String normalizedPhone, String message, UUID dispatchIdempotencyKey) {
        return sendPayload(normalizedPhone, message, dispatchIdempotencyKey, false);
    }

    private SmsSendResult sendPayload(String normalizedPhone, String messageText, UUID dispatchIdempotencyKey, boolean includeDltTemplate) {
        if (apiUrl.isBlank() || authToken.isBlank()) {
            log.warn("SMS gateway misconfigured (apiUrl or authToken missing); idempotencyKey={}", dispatchIdempotencyKey);
            return new SmsSendResult(OutcomeType.DEFINITE_NON_ACCEPTANCE, TransportStage.PRE_CONNECT_NOT_SENT,
                    providerName, null, null, "CONFIG_MISSING");
        }
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("to", normalizedPhone);
            payload.put("message", messageText);
            payload.put("idempotencyKey", dispatchIdempotencyKey.toString());
            if (!senderId.isBlank()) payload.put("senderId", senderId);
            if (!dltEntityId.isBlank()) payload.put("dltEntityId", dltEntityId);
            if (includeDltTemplate && !dltTemplateId.isBlank()) payload.put("dltTemplateId", dltTemplateId);

            String body = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(apiUrl))
                    .timeout(Duration.ofMillis(readTimeoutMs))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + authToken)
                    .header("Idempotency-Key", dispatchIdempotencyKey.toString())
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            int code = response.statusCode();
            JsonNode json = parseJsonSafely(response.body());
            String msgId = json != null && json.hasNonNull("messageId") ? json.get("messageId").asText() : null;
            String respCode = json != null && json.hasNonNull("code") ? json.get("code").asText() : ("HTTP_" + code);

            if (code >= 200 && code < 300) {
                if (msgId == null || msgId.isBlank()) {
                    log.warn("SMS gateway returned 2xx without messageId; treating as AMBIGUOUS key={} dest={}",
                            dispatchIdempotencyKey, maskPhone(normalizedPhone));
                    return new SmsSendResult(OutcomeType.AMBIGUOUS, TransportStage.PROVIDER_RESPONDED,
                            providerName, null, code, "MISSING_MESSAGE_ID");
                }
                log.info("SMS accepted by provider={} key={} msgId={} dest={}",
                        providerName, dispatchIdempotencyKey, msgId, maskPhone(normalizedPhone));
                return new SmsSendResult(OutcomeType.DEFINITE_ACCEPTANCE, TransportStage.PROVIDER_RESPONDED,
                        providerName, msgId, code, respCode);
            }
            if (code == 401 || code == 403 || code == 400 || code == 422) {
                log.warn("SMS rejected by provider={} status={} key={} dest={}",
                        providerName, code, dispatchIdempotencyKey, maskPhone(normalizedPhone));
                return new SmsSendResult(OutcomeType.PERMANENT_REJECTION, TransportStage.PROVIDER_RESPONDED,
                        providerName, null, code, respCode);
            }
            if (code == 429 || code >= 500) {
                log.warn("SMS provider transient/ambiguous status={} key={} dest={}",
                        code, dispatchIdempotencyKey, maskPhone(normalizedPhone));
                return new SmsSendResult(OutcomeType.AMBIGUOUS, TransportStage.PROVIDER_RESPONDED,
                        providerName, msgId, code, respCode);
            }
            return new SmsSendResult(OutcomeType.AMBIGUOUS, TransportStage.PROVIDER_RESPONDED,
                    providerName, msgId, code, respCode);
        } catch (HttpConnectTimeoutException | ConnectException ex) {
            log.warn("SMS pre-connect failure key={} dest={} reason={}",
                    dispatchIdempotencyKey, maskPhone(normalizedPhone), ex.getClass().getSimpleName());
            return new SmsSendResult(OutcomeType.DEFINITE_NON_ACCEPTANCE, TransportStage.PRE_CONNECT_NOT_SENT,
                    providerName, null, null, "CONNECT_FAILED");
        } catch (HttpTimeoutException ex) {
            log.warn("SMS read timeout (ambiguous delivery) key={} dest={}",
                    dispatchIdempotencyKey, maskPhone(normalizedPhone));
            return new SmsSendResult(OutcomeType.AMBIGUOUS, TransportStage.IN_FLIGHT_OR_POST_TRANSMIT,
                    providerName, null, null, "READ_TIMEOUT");
        } catch (Exception ex) {
            log.warn("SMS transport error key={} dest={} type={}",
                    dispatchIdempotencyKey, maskPhone(normalizedPhone), ex.getClass().getSimpleName());
            return new SmsSendResult(OutcomeType.AMBIGUOUS, TransportStage.IN_FLIGHT_OR_POST_TRANSMIT,
                    providerName, null, null, "TRANSPORT_ERROR");
        }
    }

    @Override
    public SmsSendResult queryStatus(UUID dispatchIdempotencyKey) {
        if (statusUrlBase.isBlank() || authToken.isBlank()) {
            return new SmsSendResult(OutcomeType.AMBIGUOUS, TransportStage.PRE_CONNECT_NOT_SENT,
                    providerName, null, null, "STATUS_ENDPOINT_UNCONFIGURED");
        }
        try {
            String base = statusUrlBase.endsWith("/") ? statusUrlBase.substring(0, statusUrlBase.length() - 1) : statusUrlBase;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(base + "/" + dispatchIdempotencyKey))
                    .timeout(Duration.ofMillis(readTimeoutMs))
                    .header("Authorization", "Bearer " + authToken)
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            int code = response.statusCode();
            JsonNode json = parseJsonSafely(response.body());
            String status = json != null && json.hasNonNull("status") ? json.get("status").asText() : "";
            String msgId = json != null && json.hasNonNull("messageId") ? json.get("messageId").asText() : null;
            if (code >= 200 && code < 300 && ("ACCEPTED".equalsIgnoreCase(status) || "DELIVERED".equalsIgnoreCase(status))) {
                return new SmsSendResult(OutcomeType.DEFINITE_ACCEPTANCE, TransportStage.PROVIDER_RESPONDED,
                        providerName, msgId, code, status);
            }
            if (code == 404 || "NOT_FOUND".equalsIgnoreCase(status)) {
                return new SmsSendResult(OutcomeType.DEFINITE_NON_ACCEPTANCE, TransportStage.PROVIDER_RESPONDED,
                        providerName, null, code, "NOT_FOUND");
            }
            if ("FAILED".equalsIgnoreCase(status) || "REJECTED".equalsIgnoreCase(status)) {
                return new SmsSendResult(OutcomeType.PERMANENT_REJECTION, TransportStage.PROVIDER_RESPONDED,
                        providerName, msgId, code, status);
            }
            return new SmsSendResult(OutcomeType.AMBIGUOUS, TransportStage.PROVIDER_RESPONDED,
                    providerName, msgId, code, "STATUS_" + code);
        } catch (Exception ex) {
            return new SmsSendResult(OutcomeType.AMBIGUOUS, TransportStage.IN_FLIGHT_OR_POST_TRANSMIT,
                    providerName, null, null, "STATUS_QUERY_ERROR");
        }
    }

    private String renderMessage(String otp) {
        return messageTemplate.replace("{{otp}}", otp);
    }

    private JsonNode parseJsonSafely(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(body);
        } catch (Exception ex) {
            return null;
        }
    }

    private String maskPhone(String phone) {
        if (phone == null || phone.length() <= 4) {
            return "****";
        }
        return "****" + phone.substring(phone.length() - 4);
    }
}
