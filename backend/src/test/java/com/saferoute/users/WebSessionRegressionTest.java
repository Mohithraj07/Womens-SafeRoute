package com.saferoute.users;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.auth.service.JwtService;
import com.saferoute.users.entity.AccountStatus;
import com.saferoute.users.entity.Role;
import com.saferoute.users.entity.User;
import com.saferoute.users.repository.RoleRepository;
import com.saferoute.users.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class WebSessionRegressionTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("saferoute_session_test")
            .withUsername("saferoute")
            .withPassword("saferoute_test_pw");

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private RoleRepository roleRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;

    private User primaryUser;
    private User otherUser;

    @BeforeEach
    void setUp() {
        if (primaryUser != null) return;
        Role userRole = roleRepository.findByName("USER").orElseThrow();

        primaryUser = new User();
        primaryUser.setFullName("Web Session User");
        primaryUser.setEmail("websession@example.com");
        primaryUser.setNormalizedEmail("websession@example.com");
        primaryUser.setMobileNumber("+919876512340");
        primaryUser.setNormalizedMobileNumber("+919876512340");
        primaryUser.setPasswordHash(passwordEncoder.encode("StrongPass@1"));
        primaryUser.setAccountStatus(AccountStatus.ACTIVE);
        primaryUser.setMobileVerified(true);
        primaryUser.setTermsAccepted(true);
        primaryUser.getRoles().add(userRole);
        primaryUser = userRepository.save(primaryUser);

        otherUser = new User();
        otherUser.setFullName("Other Session User");
        otherUser.setEmail("othersession@example.com");
        otherUser.setNormalizedEmail("othersession@example.com");
        otherUser.setMobileNumber("+919876512341");
        otherUser.setNormalizedMobileNumber("+919876512341");
        otherUser.setPasswordHash(passwordEncoder.encode("StrongPass@1"));
        otherUser.setAccountStatus(AccountStatus.ACTIVE);
        otherUser.setMobileVerified(true);
        otherUser.setTermsAccepted(true);
        otherUser.getRoles().add(userRole);
        otherUser = userRepository.save(otherUser);
    }

    @Test
    void webLoginCurrentSessionRotationAndProtection() throws Exception {
        // 1. Web login -> receives HttpOnly refresh cookie scoped to /api/v1/auth
        MvcResult webLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"websession@example.com\",\"password\":\"StrongPass@1\",\"clientType\":\"WEB\",\"deviceName\":\"Chrome\"}"))
                .andExpect(status().isOk())
                .andReturn();

        Cookie refreshCookie = webLogin.getResponse().getCookie("saferoute_refresh_token");
        Cookie xsrfCookie = webLogin.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(refreshCookie);
        assertTrue(refreshCookie.isHttpOnly());
        assertEquals("/api/v1/auth", refreshCookie.getPath());

        String webAccessToken = objectMapper.readTree(webLogin.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();

        // 2. Also create a second (MOBILE) session for the same user
        MvcResult mobileLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"websession@example.com\",\"password\":\"StrongPass@1\",\"clientType\":\"MOBILE\",\"deviceName\":\"Pixel 8\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String mobileAccessToken = objectMapper.readTree(mobileLogin.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();
        String mobileRefreshToken = objectMapper.readTree(mobileLogin.getResponse().getContentAsString())
                .path("data").path("refreshToken").asText();

        // 3. Web calls /users/me/sessions WITHOUT cookie (mimicking browser path scoping):
        //    must show 2 sessions, with exactly ONE current=true (the Web session)
        MvcResult webSessionsRes = mockMvc.perform(get("/api/v1/users/me/sessions")
                        .header("Authorization", "Bearer " + webAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andReturn();

        JsonNode sessions = objectMapper.readTree(webSessionsRes.getResponse().getContentAsString()).path("data");
        String webSessionId = null;
        String mobileSessionId = null;
        int currentCount = 0;
        for (JsonNode s : sessions) {
            if (s.path("current").asBoolean()) {
                currentCount++;
                webSessionId = s.path("sessionId").asText();
            } else {
                mobileSessionId = s.path("sessionId").asText();
            }
        }
        assertEquals(1, currentCount);
        assertNotNull(webSessionId);
        assertNotNull(mobileSessionId);

        // 4. Attempting to individually revoke the CURRENT web session must fail (400)
        mockMvc.perform(delete("/api/v1/users/me/sessions/" + webSessionId)
                        .header("Authorization", "Bearer " + webAccessToken))
                .andExpect(status().isBadRequest());

        // 5. Refresh-token rotation on WEB preserves current=true on the rotated session
        MvcResult refreshRes = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(refreshCookie, xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientType\":\"WEB\"}"))
                .andExpect(status().isOk())
                .andReturn();

        Cookie rotatedCookie = refreshRes.getResponse().getCookie("saferoute_refresh_token");
        Cookie rotatedXsrf = refreshRes.getResponse().getCookie("XSRF-TOKEN");
        String rotatedAccessToken = objectMapper.readTree(refreshRes.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();

        MvcResult afterRotateSessions = mockMvc.perform(get("/api/v1/users/me/sessions")
                        .header("Authorization", "Bearer " + rotatedAccessToken))
                .andExpect(status().isOk())
                .andReturn();
        int rotatedCurrentCount = 0;
        for (JsonNode s : objectMapper.readTree(afterRotateSessions.getResponse().getContentAsString()).path("data")) {
            if (s.path("current").asBoolean()) rotatedCurrentCount++;
        }
        assertEquals(1, rotatedCurrentCount);

        // 6. Android X-Refresh-Token compatibility still identifies mobile session as current
        mockMvc.perform(get("/api/v1/users/me/sessions")
                        .header("Authorization", "Bearer " + mobileAccessToken)
                        .header("X-Refresh-Token", mobileRefreshToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.sessionId=='" + mobileSessionId + "')].current").value(true));

        // 7. Other session remains individually revocable
        mockMvc.perform(delete("/api/v1/users/me/sessions/" + mobileSessionId)
                        .header("Authorization", "Bearer " + rotatedAccessToken))
                .andExpect(status().isOk());

        // 8. Mismatched sid claim (another user's JWT with random sid) is safely ignored
        String mismatchedToken = jwtService.generateAccessToken(otherUser, UUID.fromString(webSessionId));
        mockMvc.perform(get("/api/v1/users/me/sessions")
                        .header("Authorization", "Bearer " + mismatchedToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        // 9. Logout revokes current web session; logout-all revokes all remaining
        mockMvc.perform(post("/api/v1/auth/logout")
                        .cookie(rotatedCookie, rotatedXsrf)
                        .header("X-XSRF-TOKEN", rotatedXsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientType\":\"WEB\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/logout-all")
                        .header("Authorization", "Bearer " + rotatedAccessToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/users/me/sessions")
                        .header("Authorization", "Bearer " + rotatedAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }
}
