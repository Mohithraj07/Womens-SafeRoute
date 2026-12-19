package com.saferoute.common.config;

import com.saferoute.audit.service.AuditKmsClient;
import com.saferoute.audit.service.DevLocalAuditKmsClient;
import com.saferoute.auth.service.OtpProvider;
import com.saferoute.notifications.service.DevMockSmsGatewayAdapter;
import com.saferoute.notifications.service.SmsGatewayAdapter;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Set;

/**
 * Fails closed at startup when running in production with missing, blank, weak,
 * or development-default cryptographic secrets, or with development-only adapters/flags.
 * Never logs secret values.
 */
@Component
public class ProductionConfigurationValidator {

    private static final Set<String> KNOWN_DEV_SECRETS = Set.of(
            "dev-only-jwt-secret-key-minimum-32-bytes-long!",
            "dev-only-token-pepper-change-in-prod",
            "dev-only-token-pepper-change-in-production-32bytes",
            "dev-only-otp-hmac-pepper-change-in-production-32b!",
            "ZGV2LW9ubHktMzItYnl0ZS1hZXMta2V5LWxvY2FsISE=",
            "ZGV2LW9ubHktMzItYnl0ZS1hdWRpdC1wc2V1ZG9ueW0taw==",
            "dev-only-peer-ack-secret-32-bytes!",
            "dev-only-rate-limit-hmac-secret-32-bytes!"
    );

    private final String appEnvironment;
    private final String jwtSecret;
    private final String tokenPepper;
    private final String otpHmacPepper;
    private final String outboxAesKeyBase64;
    private final String fencingPeerAckSecret;
    private final String auditPseudonymKeyBase64;
    private final String auditKmsKeyUri;
    private final boolean otpDevExpose;
    private final String routingProvider;
    private final String fencingDriver;
    private final String fencingControlPlaneUrl;
    private final String fencingAuthToken;
    private final OtpProvider otpProvider;
    private final SmsGatewayAdapter smsGatewayAdapter;
    private final boolean cookieSecure;
    private final boolean apiDocsEnabled;
    private final boolean swaggerUiEnabled;
    private final String rateLimitIdentifierHmacSecret;
    private final AuditKmsClient auditKmsClient;
    private final String graphhopperBaseUrl;

    public ProductionConfigurationValidator(
            String appEnvironment,
            String jwtSecret,
            String tokenPepper,
            String otpHmacPepper,
            String outboxAesKeyBase64,
            String fencingPeerAckSecret,
            String auditPseudonymKeyBase64,
            String auditKmsKeyUri,
            boolean otpDevExpose,
            String routingProvider,
            String fencingDriver,
            String fencingControlPlaneUrl,
            String fencingAuthToken,
            OtpProvider otpProvider,
            SmsGatewayAdapter smsGatewayAdapter) {
        this(appEnvironment, jwtSecret, tokenPepper, otpHmacPepper, outboxAesKeyBase64,
                fencingPeerAckSecret, auditPseudonymKeyBase64, auditKmsKeyUri, otpDevExpose,
                routingProvider, fencingDriver, fencingControlPlaneUrl, fencingAuthToken,
                otpProvider, smsGatewayAdapter, true, false, false,
                "prod-placeholder-rate-limit-secret-32-bytes!");
    }

    public ProductionConfigurationValidator(
            String appEnvironment,
            String jwtSecret,
            String tokenPepper,
            String otpHmacPepper,
            String outboxAesKeyBase64,
            String fencingPeerAckSecret,
            String auditPseudonymKeyBase64,
            String auditKmsKeyUri,
            boolean otpDevExpose,
            String routingProvider,
            String fencingDriver,
            String fencingControlPlaneUrl,
            String fencingAuthToken,
            OtpProvider otpProvider,
            SmsGatewayAdapter smsGatewayAdapter,
            boolean cookieSecure,
            boolean apiDocsEnabled,
            boolean swaggerUiEnabled,
            String rateLimitIdentifierHmacSecret) {
        this(appEnvironment, jwtSecret, tokenPepper, otpHmacPepper, outboxAesKeyBase64,
                fencingPeerAckSecret, auditPseudonymKeyBase64, auditKmsKeyUri, otpDevExpose,
                routingProvider, fencingDriver, fencingControlPlaneUrl, fencingAuthToken,
                otpProvider, smsGatewayAdapter, cookieSecure, apiDocsEnabled, swaggerUiEnabled,
                rateLimitIdentifierHmacSecret,
                new AuditKmsClient() {
                    @Override public String providerName() { return "test-kms"; }
                    @Override public boolean isLocalDevClient() { return false; }
                    @Override public boolean isAvailable() { return true; }
                    @Override public byte[] wrapDataKey(String u, byte[] k) { return k; }
                    @Override public byte[] unwrapDataKey(String u, byte[] k) { return k; }
                    @Override public KmsKeyMetadata rotateKey(String u, String id) { return new KmsKeyMetadata(id, "v1", true, true); }
                    @Override public void revokeKey(String u, String id) {}
                },
                "http://graphhopper:8989");
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ProductionConfigurationValidator(
            @Value("${saferoute.environment:development}") String appEnvironment,
            @Value("${saferoute.jwt.secret:}") String jwtSecret,
            @Value("${saferoute.security.token-pepper:}") String tokenPepper,
            @Value("${saferoute.crypto.otp-hmac-pepper:}") String otpHmacPepper,
            @Value("${saferoute.crypto.outbox-aes-key-base64:}") String outboxAesKeyBase64,
            @Value("${saferoute.fencing.peer-ack-secret:}") String fencingPeerAckSecret,
            @Value("${saferoute.crypto.audit-pseudonym-key-base64:}") String auditPseudonymKeyBase64,
            @Value("${saferoute.kms.audit-key-uri:}") String auditKmsKeyUri,
            @Value("${saferoute.otp.dev-expose-in-response:false}") boolean otpDevExpose,
            @Value("${saferoute.routing.provider:dev-mock}") String routingProvider,
            @Value("${saferoute.fencing.driver:local}") String fencingDriver,
            @Value("${saferoute.fencing.control-plane-url:}") String fencingControlPlaneUrl,
            @Value("${saferoute.fencing.auth-token:}") String fencingAuthToken,
            OtpProvider otpProvider,
            SmsGatewayAdapter smsGatewayAdapter,
            @Value("${saferoute.security.cookie-secure:false}") boolean cookieSecure,
            @Value("${springdoc.api-docs.enabled:true}") boolean apiDocsEnabled,
            @Value("${springdoc.swagger-ui.enabled:true}") boolean swaggerUiEnabled,
            @Value("${saferoute.rate-limit.identifier-hmac-secret:}") String rateLimitIdentifierHmacSecret,
            AuditKmsClient auditKmsClient,
            @Value("${saferoute.routing.graphhopper.base-url:}") String graphhopperBaseUrl) {
        this.appEnvironment = appEnvironment;
        this.jwtSecret = jwtSecret;
        this.tokenPepper = tokenPepper;
        this.otpHmacPepper = otpHmacPepper;
        this.outboxAesKeyBase64 = outboxAesKeyBase64;
        this.fencingPeerAckSecret = fencingPeerAckSecret;
        this.auditPseudonymKeyBase64 = auditPseudonymKeyBase64;
        this.auditKmsKeyUri = auditKmsKeyUri;
        this.otpDevExpose = otpDevExpose;
        this.routingProvider = routingProvider;
        this.fencingDriver = fencingDriver;
        this.fencingControlPlaneUrl = fencingControlPlaneUrl;
        this.fencingAuthToken = fencingAuthToken;
        this.otpProvider = otpProvider;
        this.smsGatewayAdapter = smsGatewayAdapter;
        this.cookieSecure = cookieSecure;
        this.apiDocsEnabled = apiDocsEnabled;
        this.swaggerUiEnabled = swaggerUiEnabled;
        this.rateLimitIdentifierHmacSecret = rateLimitIdentifierHmacSecret;
        this.auditKmsClient = auditKmsClient;
        this.graphhopperBaseUrl = graphhopperBaseUrl;
    }

    @PostConstruct
    public void validate() {
        if (!"production".equalsIgnoreCase(appEnvironment)) {
            return;
        }

        validateSecret("saferoute.jwt.secret", jwtSecret, 32);
        validateSecret("saferoute.security.token-pepper", tokenPepper, 32);
        validateSecret("saferoute.crypto.otp-hmac-pepper", otpHmacPepper, 32);
        validateSecret("saferoute.fencing.peer-ack-secret", fencingPeerAckSecret, 32);
        validateSecret("saferoute.rate-limit.identifier-hmac-secret", rateLimitIdentifierHmacSecret, 32);
        validateBase64Aes256Key("saferoute.crypto.outbox-aes-key-base64", outboxAesKeyBase64);

        if (!cookieSecure) {
            throw new IllegalStateException("Production requires saferoute.security.cookie-secure=true");
        }
        if (apiDocsEnabled || swaggerUiEnabled) {
            throw new IllegalStateException("Production forbids public Swagger/OpenAPI (springdoc.api-docs.enabled / swagger-ui.enabled must be false)");
        }

        if (auditKmsKeyUri == null || auditKmsKeyUri.isBlank()) {
            throw new IllegalStateException("Production requires saferoute.kms.audit-key-uri");
        }
        if (auditKmsClient == null || auditKmsClient.isLocalDevClient()) {
            throw new IllegalStateException("Production forbids DevLocalAuditKmsClient; configure saferoute.kms.provider=http");
        }
        if (isKnownDevDefault(auditPseudonymKeyBase64)) {
            throw new IllegalStateException("Production rejects development default for saferoute.crypto.audit-pseudonym-key-base64");
        }

        if (otpDevExpose) {
            throw new IllegalStateException("Production forbids saferoute.otp.dev-expose-in-response=true");
        }
        if (otpProvider == null || otpProvider.isMockAdapter()) {
            throw new IllegalStateException("Production forbids DevMockOtpProvider / mock OtpProvider");
        }
        if (smsGatewayAdapter == null || smsGatewayAdapter instanceof DevMockSmsGatewayAdapter) {
            throw new IllegalStateException("Production forbids DevMockSmsGatewayAdapter");
        }
        if ("dev-mock".equalsIgnoreCase(routingProvider) || graphhopperBaseUrl == null || graphhopperBaseUrl.isBlank()) {
            throw new IllegalStateException("Production forbids dev-mock routing and requires saferoute.routing.graphhopper.base-url");
        }
        if (!"http".equalsIgnoreCase(fencingDriver)
                || fencingControlPlaneUrl == null || fencingControlPlaneUrl.isBlank()
                || fencingAuthToken == null || fencingAuthToken.isBlank()) {
            throw new IllegalStateException("Production requires saferoute.fencing.driver=http with control-plane-url and auth-token");
        }
    }

    private void validateSecret(String propertyName, String value, int minBytes) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Production requires non-blank " + propertyName);
        }
        if (isKnownDevDefault(value)) {
            throw new IllegalStateException("Production rejects development default for " + propertyName);
        }
        if (value.getBytes(StandardCharsets.UTF_8).length < minBytes) {
            throw new IllegalStateException("Production requires " + propertyName + " to be at least " + minBytes + " bytes");
        }
    }

    private void validateBase64Aes256Key(String propertyName, String base64Value) {
        if (base64Value == null || base64Value.isBlank()) {
            throw new IllegalStateException("Production requires non-blank " + propertyName);
        }
        if (isKnownDevDefault(base64Value)) {
            throw new IllegalStateException("Production rejects development default for " + propertyName);
        }
        final byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(base64Value.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Production requires valid Base64 for " + propertyName);
        }
        if (decoded.length != 32) {
            throw new IllegalStateException("Production requires " + propertyName + " to decode to exactly 32 bytes (AES-256)");
        }
    }

    private boolean isKnownDevDefault(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        return KNOWN_DEV_SECRETS.contains(trimmed)
                || trimmed.startsWith("dev-only-")
                || trimmed.startsWith("replace-with-");
    }
}
