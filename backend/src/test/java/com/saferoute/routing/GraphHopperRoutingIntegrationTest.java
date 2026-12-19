package com.saferoute.routing;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.auth.dto.LoginRequest;
import com.saferoute.auth.dto.RegisterRequest;
import com.saferoute.auth.dto.VerifyOtpRequest;
import com.saferoute.auth.entity.ClientType;
import com.saferoute.auth.entity.OtpPurpose;
import com.saferoute.common.exception.ServiceUnavailableException;
import com.saferoute.routing.dto.RouteCalculationRequest;
import com.saferoute.routing.dto.RouteCandidate;
import com.saferoute.routing.service.GraphHopperRoutingAdapter;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class GraphHopperRoutingIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("saferoute_test")
            .withUsername("saferoute")
            .withPassword("saferoute_test_pwd");

    static HttpServer ghServer;
    static int ghPort;
    static final AtomicBoolean ghHealthy = new AtomicBoolean(true);
    static final AtomicReference<String> lastQuery = new AtomicReference<>();

    static {
        try {
            ghServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            ghPort = ghServer.getAddress().getPort();
            ghServer.createContext("/health", ex -> {
                int code = ghHealthy.get() ? 200 : 503;
                byte[] body = (ghHealthy.get() ? "OK" : "DOWN").getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(code, body.length);
                try (OutputStream os = ex.getResponseBody()) { os.write(body); }
            });
            ghServer.createContext("/route", ex -> {
                lastQuery.set(ex.getRequestURI().getQuery());
                if (!ghHealthy.get()) {
                    ex.sendResponseHeaders(503, 0);
                    ex.close();
                    return;
                }
                String json = """
                        {
                          "paths": [
                            {
                              "distance": 2150.0,
                              "time": 1548000,
                              "points": {
                                "type": "LineString",
                                "coordinates": [[77.5713, 12.9767], [77.5810, 12.9780], [77.5907, 12.9796]]
                              }
                            },
                            {
                              "distance": 2400.0,
                              "time": 1720000,
                              "points": {
                                "type": "LineString",
                                "coordinates": [[77.5713, 12.9767], [77.5820, 12.9750], [77.5907, 12.9796]]
                              }
                            }
                          ]
                        }
                        """;
                byte[] body = json.getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200, body.length);
                try (OutputStream os = ex.getResponseBody()) { os.write(body); }
            });
            ghServer.start();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("saferoute.routing.provider", () -> "graphhopper");
        registry.add("saferoute.routing.graphhopper.base-url", () -> "http://127.0.0.1:" + ghPort);
        registry.add("saferoute.otp.dev-expose-in-response", () -> "true");
        registry.add("saferoute.environment", () -> "development");
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @BeforeEach
    void resetServer() {
        ghHealthy.set(true);
        lastQuery.set(null);
    }

    @AfterEach
    void restoreHealthy() {
        ghHealthy.set(true);
    }

    @Test
    void adapterValidatesProfilesCoordinatesAndAlternativeLimits() {
        GraphHopperRoutingAdapter adapter = new GraphHopperRoutingAdapter(
                "http://127.0.0.1:" + ghPort, 2000L, "foot", objectMapper);

        assertThat(adapter.isHealthy()).isTrue();
        assertThrows(IllegalArgumentException.class, () -> adapter.calculateRoutes(
                new RouteCalculationRequest(12.9767, 77.5713, 12.9796, 77.5907, "bicycle", 3)));
        assertThrows(IllegalArgumentException.class, () -> adapter.calculateRoutes(
                new RouteCalculationRequest(12.9767, 77.5713, 12.9767, 77.5713, "foot", 3)));

        List<RouteCandidate> single = adapter.calculateRoutes(
                new RouteCalculationRequest(12.9767, 77.5713, 12.9796, 77.5907, "foot", 1));
        assertThat(single).hasSize(1);
        assertThat(lastQuery.get()).contains("point=12.976700,77.571300", "point=12.979600,77.590700", "profile=foot");

        ghHealthy.set(false);
        assertThat(adapter.isHealthy()).isFalse();
        assertThrows(ServiceUnavailableException.class, () -> adapter.calculateRoutes(
                new RouteCalculationRequest(12.9767, 77.5713, 12.9796, 77.5907, "foot", 3)));
    }

    @Test
    void authenticatedUserCalculatesScoredGraphHopperRoutesWhileUnauthenticatedIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/routes/calculate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originLat\":12.9767,\"originLng\":77.5713,\"destinationLat\":12.9796,\"destinationLng\":77.5907,\"profile\":\"foot\",\"maxAlternatives\":3}"))
                .andExpect(status().isUnauthorized());

        String email = "gh.int." + System.nanoTime() + "@example.com";
        String phone = "+9198" + String.valueOf(Math.abs(System.nanoTime())).substring(0, 8);
        String pwd = "StrongPassword@123!";

        MvcResult regRes = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("GH User", email, phone, pwd, true))))
                .andExpect(status().isCreated())
                .andReturn();
        String devOtp = objectMapper.readTree(regRes.getResponse().getContentAsString())
                .path("data").path("devOtp").asText();
        assertThat(devOtp).hasSize(6);

        mockMvc.perform(post("/api/v1/auth/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new VerifyOtpRequest(phone, devOtp, OtpPurpose.REGISTRATION))))
                .andExpect(status().isOk());

        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LoginRequest(email, pwd, ClientType.WEB, "Test Browser", null))))
                .andExpect(status().isOk())
                .andReturn();
        String jwt = objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();

        mockMvc.perform(get("/api/v1/routes/health")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.provider").value("graphhopper"))
                .andExpect(jsonPath("$.data.healthy").value(true));

        mockMvc.perform(post("/api/v1/routes/calculate")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originLat\":12.9767,\"originLng\":77.5713,\"destinationLat\":12.9796,\"destinationLng\":77.5907,\"profile\":\"foot\",\"maxAlternatives\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].providerName").value("graphhopper"))
                .andExpect(jsonPath("$.data[0].rawSafetyScore").value(50.0))
                .andExpect(jsonPath("$.data[0].confidenceScore").value(0.0));

        // Unsupported profile -> 400 Bad Request
        mockMvc.perform(post("/api/v1/routes/calculate")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originLat\":12.9767,\"originLng\":77.5713,\"destinationLat\":12.9796,\"destinationLng\":77.5907,\"profile\":\"rocket\",\"maxAlternatives\":3}"))
                .andExpect(status().isBadRequest());

        // GraphHopper down -> 503 Service Unavailable (no mock fallback)
        ghHealthy.set(false);
        mockMvc.perform(post("/api/v1/routes/calculate")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originLat\":12.9767,\"originLng\":77.5713,\"destinationLat\":12.9796,\"destinationLng\":77.5907,\"profile\":\"foot\",\"maxAlternatives\":3}"))
                .andExpect(status().isServiceUnavailable());
    }
}
