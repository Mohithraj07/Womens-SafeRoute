package com.saferoute.audit.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

/**
 * Production HTTP external KMS adapter supporting envelope wrap/unwrap, rotation,
 * revocation, health checks, and fail-closed timeout/access-denied handling.
 */
@Component
@ConditionalOnProperty(name = "saferoute.kms.provider", havingValue = "http")
public class HttpExternalAuditKmsClient implements AuditKmsClient {

    private static final Logger log = LoggerFactory.getLogger(HttpExternalAuditKmsClient.class);

    private final String baseUrl;
    private final String authToken;
    private final long timeoutMs;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public HttpExternalAuditKmsClient(
            ObjectMapper objectMapper,
            @Value("${saferoute.kms.base-url:}") String baseUrl,
            @Value("${saferoute.kms.auth-token:}") String authToken,
            @Value("${saferoute.kms.timeout-ms:3000}") long timeoutMs) {
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl == null ? "" : (baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl.trim());
        this.authToken = authToken == null ? "" : authToken.trim();
        this.timeoutMs = Math.max(500L, timeoutMs);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(this.timeoutMs))
                .build();
    }

    @Override
    public String providerName() {
        return "http-external-kms";
    }

    @Override
    public boolean isLocalDevClient() {
        return false;
    }

    @Override
    public boolean isAvailable() {
        if (baseUrl.isBlank() || authToken.isBlank()) {
            return false;
        }
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/v1/kms/health"))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Authorization", "Bearer " + authToken)
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            return resp.statusCode() >= 200 && resp.statusCode() < 300;
        } catch (Exception ex) {
            return false;
        }
    }

    @Override
    public byte[] wrapDataKey(String keyUri, byte[] plaintextDataKey) {
        JsonNode node = postJson("/v1/kms/wrap", Map.of(
                "keyUri", keyUri,
                "plaintextBase64", Base64.getEncoder().encodeToString(plaintextDataKey)
        ));
        String wrapped = node.path("wrappedKeyBase64").asText("");
        if (wrapped.isBlank()) {
            throw new KmsOperationException("KMS wrap response missing wrappedKeyBase64", false, false);
        }
        return Base64.getDecoder().decode(wrapped);
    }

    @Override
    public byte[] unwrapDataKey(String keyUri, byte[] wrappedDataKey) {
        JsonNode node = postJson("/v1/kms/unwrap", Map.of(
                "keyUri", keyUri,
                "wrappedKeyBase64", Base64.getEncoder().encodeToString(wrappedDataKey)
        ));
        String plain = node.path("plaintextBase64").asText("");
        if (plain.isBlank()) {
            throw new KmsOperationException("KMS unwrap response missing plaintextBase64", false, false);
        }
        return Base64.getDecoder().decode(plain);
    }

    @Override
    public KmsKeyMetadata rotateKey(String keyUri, String newKeyId) {
        JsonNode node = postJson("/v1/kms/rotate", Map.of(
                "keyUri", keyUri,
                "newKeyId", newKeyId
        ));
        return new KmsKeyMetadata(
                node.path("keyId").asText(newKeyId),
                node.path("version").asText("v1"),
                node.path("active").asBoolean(true),
                true
        );
    }

    @Override
    public void revokeKey(String keyUri, String keyId) {
        postJson("/v1/kms/revoke", Map.of(
                "keyUri", keyUri,
                "keyId", keyId
        ));
    }

    private JsonNode postJson(String path, Map<String, Object> body) {
        if (baseUrl.isBlank() || authToken.isBlank()) {
            throw new KmsOperationException("External KMS baseUrl/authToken not configured", false, false);
        }
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + path))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + authToken)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            int status = resp.statusCode();
            if (status == 401 || status == 403) {
                log.warn("External KMS access denied path={} status={}", path, status);
                throw new KmsOperationException("KMS access denied", true, false);
            }
            if (status == 404) {
                throw new KmsOperationException("KMS key not found", false, false);
            }
            if (status < 200 || status >= 300) {
                throw new KmsOperationException("KMS error status=" + status, false, false);
            }
            return objectMapper.readTree(resp.body());
        } catch (KmsOperationException ex) {
            throw ex;
        } catch (HttpTimeoutException ex) {
            log.warn("External KMS timeout path={}", path);
            throw new KmsOperationException("KMS request timed out", false, true);
        } catch (Exception ex) {
            throw new KmsOperationException("KMS communication failed: " + ex.getClass().getSimpleName(), false, false);
        }
    }
}
