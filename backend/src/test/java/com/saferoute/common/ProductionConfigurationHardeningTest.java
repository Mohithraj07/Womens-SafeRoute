package com.saferoute.common;

import com.saferoute.audit.service.AuditKmsClient;
import com.saferoute.auth.service.DevMockOtpProvider;
import com.saferoute.auth.service.OtpProvider;
import com.saferoute.auth.service.RateLimitService;
import com.saferoute.auth.service.RefreshCookieHelper;
import com.saferoute.common.config.ProductionConfigurationValidator;
import com.saferoute.notifications.service.DevMockSmsGatewayAdapter;
import com.saferoute.notifications.service.SmsGatewayAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProductionConfigurationHardeningTest {

    private static final String VALID_SECRET = "prod-strong-random-secret-key-at-least-32-bytes!";
    private static final String VALID_AES_B64 = Base64.getEncoder().encodeToString(
            "prod-strong-32-byte-aes-256-key!".getBytes());

    private OtpProvider realOtpProvider() {
        OtpProvider p = mock(OtpProvider.class);
        when(p.isMockAdapter()).thenReturn(false);
        return p;
    }

    private SmsGatewayAdapter realSmsGateway() {
        return mock(SmsGatewayAdapter.class);
    }

    private ProductionConfigurationValidator validator(
            String env,
            String jwtSecret,
            String tokenPepper,
            String otpHmacPepper,
            String outboxAesKey,
            String peerAckSecret,
            String auditKeyB64,
            String kmsUri,
            boolean otpDevExpose,
            String routingProvider,
            String fencingDriver,
            String fencingUrl,
            String fencingToken,
            OtpProvider otpProvider,
            SmsGatewayAdapter smsGateway) {
        return new ProductionConfigurationValidator(
                env, jwtSecret, tokenPepper, otpHmacPepper, outboxAesKey,
                peerAckSecret, auditKeyB64, kmsUri, otpDevExpose,
                routingProvider, fencingDriver, fencingUrl, fencingToken,
                otpProvider, smsGateway);
    }

    private ProductionConfigurationValidator validProdValidator() {
        return validator(
                "production",
                VALID_SECRET,
                VALID_SECRET,
                VALID_SECRET,
                VALID_AES_B64,
                VALID_SECRET,
                VALID_AES_B64,
                "projects/prod/locations/asia-south1/keyRings/sr/cryptoKeys/audit",
                false,
                "graphhopper",
                "http",
                "https://fencing.internal:8443",
                "prod-fencing-token-xyz",
                realOtpProvider(),
                realSmsGateway()
        );
    }

    @Test
    void validProductionConfigurationPasses() {
        assertDoesNotThrow(() -> validProdValidator().validate());
    }

    @Test
    void productionFailsWhenJwtSecretMissingOrBlank() {
        var missing = validator("production", "", VALID_SECRET, VALID_SECRET, VALID_AES_B64, VALID_SECRET,
                VALID_AES_B64, "kms://key", false, "graphhopper", "http", "https://f", "tok",
                realOtpProvider(), realSmsGateway());
        assertThrows(IllegalStateException.class, missing::validate);
    }

    @Test
    void productionFailsWhenTokenHashingSecretMissing() {
        var missing = validator("production", VALID_SECRET, "  ", VALID_SECRET, VALID_AES_B64, VALID_SECRET,
                VALID_AES_B64, "kms://key", false, "graphhopper", "http", "https://f", "tok",
                realOtpProvider(), realSmsGateway());
        assertThrows(IllegalStateException.class, missing::validate);
    }

    @Test
    void productionFailsWhenOtpEncryptionSecretMissing() {
        var missingAes = validator("production", VALID_SECRET, VALID_SECRET, VALID_SECRET, "", VALID_SECRET,
                VALID_AES_B64, "kms://key", false, "graphhopper", "http", "https://f", "tok",
                realOtpProvider(), realSmsGateway());
        assertThrows(IllegalStateException.class, missingAes::validate);

        var missingHmac = validator("production", VALID_SECRET, VALID_SECRET, "", VALID_AES_B64, VALID_SECRET,
                VALID_AES_B64, "kms://key", false, "graphhopper", "http", "https://f", "tok",
                realOtpProvider(), realSmsGateway());
        assertThrows(IllegalStateException.class, missingHmac::validate);
    }

    @Test
    void productionFailsWhenRevocationPeerAckSecretMissing() {
        var missing = validator("production", VALID_SECRET, VALID_SECRET, VALID_SECRET, VALID_AES_B64, "",
                VALID_AES_B64, "kms://key", false, "graphhopper", "http", "https://f", "tok",
                realOtpProvider(), realSmsGateway());
        assertThrows(IllegalStateException.class, missing::validate);
    }

    @Test
    void productionRejectsDevelopmentDefaultSecretsAndWeakSizes() {
        var devJwt = validator("production", "dev-only-jwt-secret-key-minimum-32-bytes-long!", VALID_SECRET,
                VALID_SECRET, VALID_AES_B64, VALID_SECRET, VALID_AES_B64, "kms://key", false,
                "graphhopper", "http", "https://f", "tok", realOtpProvider(), realSmsGateway());
        assertThrows(IllegalStateException.class, devJwt::validate);

        var devAes = validator("production", VALID_SECRET, VALID_SECRET, VALID_SECRET,
                "ZGV2LW9ubHktMzItYnl0ZS1hZXMta2V5LWxvY2FsISE=", VALID_SECRET, VALID_AES_B64,
                "kms://key", false, "graphhopper", "http", "https://f", "tok", realOtpProvider(), realSmsGateway());
        assertThrows(IllegalStateException.class, devAes::validate);

        var shortJwt = validator("production", "too-short", VALID_SECRET, VALID_SECRET, VALID_AES_B64, VALID_SECRET,
                VALID_AES_B64, "kms://key", false, "graphhopper", "http", "https://f", "tok",
                realOtpProvider(), realSmsGateway());
        assertThrows(IllegalStateException.class, shortJwt::validate);
    }

    @Test
    void productionRejectsDevOtpExposureAndMockOtpAdapters() {
        var otpExpose = validator("production", VALID_SECRET, VALID_SECRET, VALID_SECRET, VALID_AES_B64, VALID_SECRET,
                VALID_AES_B64, "kms://key", true, "graphhopper", "http", "https://f", "tok",
                realOtpProvider(), realSmsGateway());
        assertThrows(IllegalStateException.class, otpExpose::validate);

        var mockOtp = validator("production", VALID_SECRET, VALID_SECRET, VALID_SECRET, VALID_AES_B64, VALID_SECRET,
                VALID_AES_B64, "kms://key", false, "graphhopper", "http", "https://f", "tok",
                new DevMockOtpProvider(), realSmsGateway());
        assertThrows(IllegalStateException.class, mockOtp::validate);

        var mockSms = validator("production", VALID_SECRET, VALID_SECRET, VALID_SECRET, VALID_AES_B64, VALID_SECRET,
                VALID_AES_B64, "kms://key", false, "graphhopper", "http", "https://f", "tok",
                realOtpProvider(), new DevMockSmsGatewayAdapter());
        assertThrows(IllegalStateException.class, mockSms::validate);
    }

    @Test
    void productionRejectsDevMockRoutingAndLocalFencing() {
        var devRouting = validator("production", VALID_SECRET, VALID_SECRET, VALID_SECRET, VALID_AES_B64, VALID_SECRET,
                VALID_AES_B64, "kms://key", false, "dev-mock", "http", "https://f", "tok",
                realOtpProvider(), realSmsGateway());
        assertThrows(IllegalStateException.class, devRouting::validate);

        var localFencing = validator("production", VALID_SECRET, VALID_SECRET, VALID_SECRET, VALID_AES_B64, VALID_SECRET,
                VALID_AES_B64, "kms://key", false, "graphhopper", "local", "", "",
                realOtpProvider(), realSmsGateway());
        assertThrows(IllegalStateException.class, localFencing::validate);
    }

    @Test
    void developmentProfileAllowsIntendedDevelopmentConfiguration() {
        var dev = validator(
                "development",
                "dev-only-jwt-secret-key-minimum-32-bytes-long!",
                "dev-only-token-pepper-change-in-production-32bytes",
                "dev-only-otp-hmac-pepper-change-in-production-32b!",
                "ZGV2LW9ubHktMzItYnl0ZS1hZXMta2V5LWxvY2FsISE=",
                "dev-only-peer-ack-secret-32-bytes!",
                "ZGV2LW9ubHktMzItYnl0ZS1hdWRpdC1wc2V1ZG9ueW0taw==",
                "",
                true,
                "dev-mock",
                "local",
                "",
                "",
                new DevMockOtpProvider(),
                new DevMockSmsGatewayAdapter()
        );
        assertDoesNotThrow(dev::validate);
    }

    @Configuration
    @EnableConfigurationProperties(DataSourceProperties.class)
    static class DataSourceTestConfig {}

    @Test
    void databaseConfigurationWorksWithNonDefaultCredentials() {
        new ApplicationContextRunner()
                .withUserConfiguration(DataSourceTestConfig.class)
                .withPropertyValues(
                        "POSTGRES_USER=custom_pg_user",
                        "POSTGRES_PASSWORD=custom_pg_pass",
                        "spring.datasource.url=jdbc:postgresql://localhost:5434/saferoute",
                        "spring.datasource.username=${DB_USERNAME:${POSTGRES_USER:saferoute}}",
                        "spring.datasource.password=${DB_PASSWORD:${POSTGRES_PASSWORD:saferoute_dev_password}}"
                )
                .run(ctx -> {
                    DataSourceProperties props = ctx.getBean(DataSourceProperties.class);
                    assertThat(props.getUsername()).isEqualTo("custom_pg_user");
                    assertThat(props.getPassword()).isEqualTo("custom_pg_pass");
                });

                new ApplicationContextRunner()
                .withUserConfiguration(DataSourceTestConfig.class)
                .withPropertyValues(
                        "spring.datasource.url=jdbc:postgresql://localhost:5434/saferoute",
                        "spring.datasource.username=explicit_spring_user",
                        "spring.datasource.password=explicit_spring_pass"
                )
                .run(ctx -> {
                    DataSourceProperties props = ctx.getBean(DataSourceProperties.class);
                    assertThat(props.getUsername()).isEqualTo("explicit_spring_user");
                    assertThat(props.getPassword()).isEqualTo("explicit_spring_pass");
                });
    }

    @Test
    void f01ProductionEnforcesCookieSecureAndCookieAttributesAreConsistent() {
        var insecureProd = new ProductionConfigurationValidator(
                "production", VALID_SECRET, VALID_SECRET, VALID_SECRET, VALID_AES_B64,
                VALID_SECRET, VALID_AES_B64, "kms://key", false, "graphhopper", "http",
                "https://f", "tok", realOtpProvider(), realSmsGateway(),
                false, false, false, VALID_SECRET);
        assertThrows(IllegalStateException.class, insecureProd::validate);

        var secureProd = new ProductionConfigurationValidator(
                "production", VALID_SECRET, VALID_SECRET, VALID_SECRET, VALID_AES_B64,
                VALID_SECRET, VALID_AES_B64, "kms://key", false, "graphhopper", "http",
                "https://f", "tok", realOtpProvider(), realSmsGateway(),
                true, false, false, VALID_SECRET);
        assertDoesNotThrow(secureProd::validate);

        // Missing property defaults cookieSecure=false via @Value
        AuditKmsClient prodKms = mock(AuditKmsClient.class);
        when(prodKms.isLocalDevClient()).thenReturn(false);
        new ApplicationContextRunner()
                .withBean(OtpProvider.class, this::realOtpProvider)
                .withBean(SmsGatewayAdapter.class, this::realSmsGateway)
                .withBean(AuditKmsClient.class, () -> prodKms)
                .withBean(ProductionConfigurationValidator.class)
                .withPropertyValues(
                        "saferoute.environment=production",
                        "saferoute.jwt.secret=" + VALID_SECRET,
                        "saferoute.security.token-pepper=" + VALID_SECRET,
                        "saferoute.crypto.otp-hmac-pepper=" + VALID_SECRET,
                        "saferoute.crypto.outbox-aes-key-base64=" + VALID_AES_B64,
                        "saferoute.fencing.peer-ack-secret=" + VALID_SECRET,
                        "saferoute.crypto.audit-pseudonym-key-base64=" + VALID_AES_B64,
                        "saferoute.kms.audit-key-uri=kms://key",
                        "saferoute.routing.provider=graphhopper",
                        "saferoute.fencing.driver=http",
                        "saferoute.fencing.control-plane-url=https://f",
                        "saferoute.fencing.auth-token=tok",
                        "springdoc.api-docs.enabled=false",
                        "springdoc.swagger-ui.enabled=false",
                        "saferoute.rate-limit.identifier-hmac-secret=" + VALID_SECRET
                )
                .run(ctx -> assertThat(ctx).hasFailed());

        RefreshCookieHelper prodHelper = new RefreshCookieHelper(true, "Lax");
        MockHttpServletResponse setResp = new MockHttpServletResponse();
        prodHelper.setAuthCookies(setResp, "dummy-refresh-token", 604800);
        List<String> setHeaders = setResp.getHeaders("Set-Cookie");
        assertThat(setHeaders.get(0)).contains("HttpOnly", "Secure", "SameSite=Lax", "Path=/api/v1/auth");

        MockHttpServletResponse clearResp = new MockHttpServletResponse();
        prodHelper.clearAuthCookies(clearResp);
        List<String> clearHeaders = clearResp.getHeaders("Set-Cookie");
        assertThat(clearHeaders.get(0)).contains("HttpOnly", "Secure", "SameSite=Lax", "Path=/api/v1/auth", "Max-Age=0");
    }

    @Test
    void f04RateLimitIdentifierHmacValidationAndPseudonymization() {
        var missingHmac = new ProductionConfigurationValidator(
                "production", VALID_SECRET, VALID_SECRET, VALID_SECRET, VALID_AES_B64,
                VALID_SECRET, VALID_AES_B64, "kms://key", false, "graphhopper", "http",
                "https://f", "tok", realOtpProvider(), realSmsGateway(),
                true, false, false, "");
        assertThrows(IllegalStateException.class, missingHmac::validate);

        assertThrows(IllegalStateException.class, () -> new RateLimitService(null, "production", "too-short"));

        RateLimitService svc1 = new RateLimitService(null, "development", VALID_SECRET);
        RateLimitService svc2 = new RateLimitService(null, "development", "another-strong-32-byte-hmac-secret!");

        String phoneHash1 = svc1.hashIdentifier("otp:issue:REGISTRATION", "+919876543210");
        String phoneHash2 = svc1.hashIdentifier("otp:issue:REGISTRATION", "9876543210");
        assertThat(phoneHash1).isEqualTo(phoneHash2);
        assertThat(phoneHash1).doesNotContain("9876543210");

        String emailHash1 = svc1.hashIdentifier("login", "  User@Example.COM ");
        String emailHash2 = svc1.hashIdentifier("login", "user@example.com");
        assertThat(emailHash1).isEqualTo(emailHash2);
        assertThat(emailHash1).doesNotContain("user").doesNotContain("example.com");

        // Domain separation & key sensitivity
        assertThat(svc1.hashIdentifier("otp:verify:REGISTRATION", "+919876543210")).isNotEqualTo(phoneHash1);
        assertThat(svc1.hashIdentifier("forgot", "user@example.com")).isNotEqualTo(emailHash1);
        assertThat(svc1.hashIdentifier("login", "+919811112222")).isNotEqualTo(phoneHash1);
        assertThat(svc2.hashIdentifier("login", "user@example.com")).isNotEqualTo(emailHash1);
    }
}
