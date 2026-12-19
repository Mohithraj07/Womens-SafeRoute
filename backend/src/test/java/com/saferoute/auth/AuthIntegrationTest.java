package com.saferoute.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.users.repository.RoleRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class AuthIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("saferoute_test")
            .withUsername("saferoute")
            .withPassword("saferoute_test_pw");

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("saferoute.otp.dev-expose-in-response", () -> "true");
        registry.add("saferoute.environment", () -> "development");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RoleRepository roleRepository;

    @Test
    void fullAuthLifecycleAndTokenRotationWithReuseDetection() throws Exception {
        // 1. Verify seeded roles from V2 migration
        assertTrue(roleRepository.findByName("USER").isPresent());
        assertTrue(roleRepository.findByName("MODERATOR").isPresent());
        assertTrue(roleRepository.findByName("ADMIN").isPresent());

        // 2. Unauthenticated request to protected endpoint returns 401
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized());

        // 3. Register user
        String registerJson = """
                {
                  "fullName": "Ananya Sharma",
                  "email": "ananya.test@example.com",
                  "mobileNumber": "9876543210",
                  "password": "StrongPass@1",
                  "termsAccepted": true
                }
                """;
        MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.accountStatus").value("PENDING_VERIFICATION"))
                .andReturn();

        JsonNode regNode = objectMapper.readTree(regResult.getResponse().getContentAsString());
        String otp = regNode.path("data").path("devOtp").asText();
        String destination = regNode.path("data").path("otpDestination").asText();
        assertFalse(otp.isBlank());

        // 4. Verify OTP activates account
        String verifyJson = """
                {
                  "destination": "%s",
                  "otp": "%s",
                  "purpose": "REGISTRATION"
                }
                """.formatted(destination, otp);
        mockMvc.perform(post("/api/v1/auth/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(verifyJson))
                .andExpect(status().isOk());

        // 5. Login as MOBILE client to test token rotation + reuse detection
        String loginJson = """
                {
                  "identifier": "ananya.test@example.com",
                  "password": "StrongPass@1",
                  "clientType": "MOBILE",
                  "deviceName": "Pixel 8"
                }
                """;
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.roles[0]").value("USER"))
                .andReturn();

        JsonNode loginNode = objectMapper.readTree(loginResult.getResponse().getContentAsString());
        String accessToken = loginNode.path("data").path("accessToken").asText();
        String refreshToken1 = loginNode.path("data").path("refreshToken").asText();
        assertNotNull(accessToken);
        assertNotNull(refreshToken1);

        // 6. Access & update protected profile
        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("Ananya Sharma"));

        mockMvc.perform(patch("/api/v1/users/me")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Ananya R. Sharma\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("Ananya R. Sharma"));

        // 7. List active sessions (with X-Refresh-Token for MOBILE client)
        mockMvc.perform(get("/api/v1/users/me/sessions")
                        .header("Authorization", "Bearer " + accessToken)
                        .header("X-Refresh-Token", refreshToken1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].current").value(true));

        // 8. Refresh token rotation
        MvcResult refreshResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken1 + "\",\"clientType\":\"MOBILE\"}"))
                .andExpect(status().isOk())
                .andReturn();

        String refreshToken2 = objectMapper.readTree(refreshResult.getResponse().getContentAsString())
                .path("data").path("refreshToken").asText();

        // 9. Reuse of old refreshToken1 must fail AND revoke the entire family (including refreshToken2)
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken1 + "\",\"clientType\":\"MOBILE\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken2 + "\",\"clientType\":\"MOBILE\"}"))
                .andExpect(status().isUnauthorized());

        // 10. Forgot password + reset password
        MvcResult forgotRes = mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"+919876543210\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String resetOtp = objectMapper.readTree(forgotRes.getResponse().getContentAsString())
                .path("data").path("devOtp").asText();

        String resetJson = """
                {
                  "destination": "+919876543210",
                  "otp": "%s",
                  "newPassword": "NewStrongPass@2"
                }
                """.formatted(resetOtp);
        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resetJson))
                .andExpect(status().isOk());

        // 11. Login with new password succeeds
        String loginNewJson = """
                {
                  "identifier": "+919876543210",
                  "password": "NewStrongPass@2",
                  "clientType": "MOBILE"
                }
                """;
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginNewJson))
                .andExpect(status().isOk());
    }
}
