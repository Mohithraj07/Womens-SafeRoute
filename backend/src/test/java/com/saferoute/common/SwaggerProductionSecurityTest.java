package com.saferoute.common;

import com.saferoute.audit.service.AuditKmsClient;
import com.saferoute.auth.service.OtpProvider;
import com.saferoute.notifications.service.SmsGatewayAdapter;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
class SwaggerProductionSecurityTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("saferoute_test")
            .withUsername("saferoute")
            .withPassword("saferoute_test_pwd");

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    class DevelopmentSwaggerEnabledTest {
        @DynamicPropertySource
        static void props(DynamicPropertyRegistry registry) {
            registry.add("spring.datasource.url", postgres::getJdbcUrl);
            registry.add("spring.datasource.username", postgres::getUsername);
            registry.add("spring.datasource.password", postgres::getPassword);
            registry.add("saferoute.environment", () -> "development");
        }

        @Autowired
        MockMvc mockMvc;

        @Test
        void swaggerAndHealthAreAccessibleInDevelopment() throws Exception {
            mockMvc.perform(get("/api/v1/health")).andExpect(status().isOk());
            mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
            mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        }
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @TestPropertySource(properties = {
            "saferoute.environment=production",
            "springdoc.api-docs.enabled=false",
            "springdoc.swagger-ui.enabled=false",
            "saferoute.security.cookie-secure=true",
            "saferoute.jwt.secret=prod-strong-random-secret-key-at-least-32-bytes!",
            "saferoute.security.token-pepper=prod-strong-random-secret-key-at-least-32-bytes!",
            "saferoute.crypto.otp-hmac-pepper=prod-strong-random-secret-key-at-least-32-bytes!",
            "saferoute.crypto.outbox-aes-key-base64=cHJvZC1zdHJvbmctMzItYnl0ZS1hZXMtMjU2LWtleSE=",
            "saferoute.fencing.peer-ack-secret=prod-strong-random-secret-key-at-least-32-bytes!",
            "saferoute.crypto.audit-pseudonym-key-base64=cHJvZC1zdHJvbmctMzItYnl0ZS1hZXMtMjU2LWtleSE=",
            "saferoute.rate-limit.identifier-hmac-secret=prod-strong-random-secret-key-at-least-32-bytes!",
            "saferoute.kms.audit-key-uri=kms://prod/audit-key",
            "saferoute.routing.provider=graphhopper",
            "saferoute.fencing.driver=http",
            "saferoute.fencing.control-plane-url=https://fencing.internal:8443",
            "saferoute.fencing.auth-token=prod-fencing-token"
    })
    class ProductionSwaggerDisabledTest {
        @DynamicPropertySource
        static void props(DynamicPropertyRegistry registry) {
            registry.add("spring.datasource.url", postgres::getJdbcUrl);
            registry.add("spring.datasource.username", postgres::getUsername);
            registry.add("spring.datasource.password", postgres::getPassword);
        }

        @MockitoBean
        OtpProvider otpProvider;

        @MockitoBean
        SmsGatewayAdapter smsGatewayAdapter;

        @MockitoBean
        AuditKmsClient auditKmsClient;

        @Autowired
        MockMvc mockMvc;

        @Test
        void swaggerEndpointsAreInaccessibleInProductionWhileHealthWorks() throws Exception {
            mockMvc.perform(get("/api/v1/health")).andExpect(status().isOk());
            mockMvc.perform(get("/v3/api-docs")).andExpect(status().is(not(200))).andExpect(status().isUnauthorized());
            mockMvc.perform(get("/v3/api-docs/swagger-config")).andExpect(status().is(not(200))).andExpect(status().isUnauthorized());
            mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().is(not(200))).andExpect(status().isUnauthorized());
            mockMvc.perform(get("/swagger-ui.html")).andExpect(status().is(not(200))).andExpect(status().isUnauthorized());
        }
    }
}
