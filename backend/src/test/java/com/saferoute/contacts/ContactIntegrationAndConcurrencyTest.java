package com.saferoute.contacts;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.auth.service.JwtService;
import com.saferoute.users.entity.AccountStatus;
import com.saferoute.users.entity.Role;
import com.saferoute.users.entity.User;
import com.saferoute.users.repository.RoleRepository;
import com.saferoute.users.repository.UserRepository;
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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ContactIntegrationAndConcurrencyTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("saferoute_contacts_test")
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
    private UserRepository userRepository;
    @Autowired
    private RoleRepository roleRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;

    private String ownerToken;
    private String otherToken;

    @BeforeEach
    void setUpUsers() {
        if (ownerToken != null) return;
        Role userRole = roleRepository.findByName("USER").orElseThrow();

        User owner = new User();
        owner.setFullName("Owner User");
        owner.setEmail("owner.contacts@example.com");
        owner.setNormalizedEmail("owner.contacts@example.com");
        owner.setMobileNumber("+919876500111");
        owner.setNormalizedMobileNumber("+919876500111");
        owner.setPasswordHash(passwordEncoder.encode("StrongPass@1"));
        owner.setAccountStatus(AccountStatus.ACTIVE);
        owner.setMobileVerified(true);
        owner.setTermsAccepted(true);
        owner.getRoles().add(userRole);
        owner = userRepository.save(owner);
        ownerToken = jwtService.generateAccessToken(owner);

        User other = new User();
        other.setFullName("Other User");
        other.setEmail("other.contacts@example.com");
        other.setNormalizedEmail("other.contacts@example.com");
        other.setMobileNumber("+919876500222");
        other.setNormalizedMobileNumber("+919876500222");
        other.setPasswordHash(passwordEncoder.encode("StrongPass@1"));
        other.setAccountStatus(AccountStatus.ACTIVE);
        other.setMobileVerified(true);
        other.setTermsAccepted(true);
        other.getRoles().add(userRole);
        other = userRepository.save(other);
        otherToken = jwtService.generateAccessToken(other);
    }

    @Test
    void crudPriorityOwnershipVerificationInvitationAndConcurrency() throws Exception {
        // 1. Unauthenticated returns 401
        mockMvc.perform(get("/api/v1/contacts")).andExpect(status().isUnauthorized());

        // 2. Create SECONDARY first, then PRIMARY -> PRIMARY must become priorityOrder=1, SECONDARY=2
        MvcResult secRes = mockMvc.perform(post("/api/v1/contacts")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Friend Intl","relationship":"FRIEND","phoneNumber":"+14155552671","priorityTier":"SECONDARY"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.priorityOrder").value(1))
                .andReturn();
        String secId = objectMapper.readTree(secRes.getResponse().getContentAsString())
                .path("data").path("id").asText();

        MvcResult priRes = mockMvc.perform(post("/api/v1/contacts")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Mom","relationship":"PARENT","phoneNumber":"9876543210","priorityTier":"PRIMARY"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.priorityOrder").value(1))
                .andExpect(jsonPath("$.data.phoneNumber").value("+919876543210"))
                .andReturn();
        String priId = objectMapper.readTree(priRes.getResponse().getContentAsString())
                .path("data").path("id").asText();

        // 3. Cross-user IDOR must return 404
        mockMvc.perform(get("/api/v1/contacts/" + priId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        // 4. Send OTP & test concurrent OTP confirmation (5 threads -> 1 wins 200, 4 fail 400)
        MvcResult otpSend = mockMvc.perform(post("/api/v1/contacts/" + priId + "/verify/send")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andReturn();
        String devOtp = objectMapper.readTree(otpSend.getResponse().getContentAsString())
                .path("data").path("devOtp").asText();

        List<Integer> otpCodes = runConcurrent(5, () ->
                mockMvc.perform(post("/api/v1/contacts/" + priId + "/verify/confirm")
                                .header("Authorization", "Bearer " + ownerToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"otp\":\"" + devOtp + "\"}"))
                        .andReturn().getResponse().getStatus());
        assertEquals(1, otpCodes.stream().filter(c -> c == 200).count());
        assertEquals(4, otpCodes.stream().filter(c -> c == 400).count());

        // After phone verify only: sosEligible=true, liveLocationSharingEligible=false
        mockMvc.perform(get("/api/v1/contacts/" + priId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sosEligible").value(true))
                .andExpect(jsonPath("$.data.liveLocationSharingEligible").value(false));

        // 5. Send invitation & test concurrent acceptance (5 threads -> 1 wins 200, 4 fail 400)
        MvcResult invSend = mockMvc.perform(post("/api/v1/contacts/" + priId + "/invite")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andReturn();
        String devInviteToken = objectMapper.readTree(invSend.getResponse().getContentAsString())
                .path("data").path("devInvitationToken").asText();

        List<Integer> invCodes = runConcurrent(5, () ->
                mockMvc.perform(post("/api/v1/contacts/invitations/respond")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"token\":\"" + devInviteToken + "\",\"action\":\"ACCEPT\"}"))
                        .andReturn().getResponse().getStatus());
        assertEquals(1, invCodes.stream().filter(c -> c == 200).count());
        assertEquals(4, invCodes.stream().filter(c -> c == 400).count());

        // Now liveLocationSharingEligible=true; revoke consent -> immediately false
        mockMvc.perform(get("/api/v1/contacts/" + priId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(jsonPath("$.data.liveLocationSharingEligible").value(true));

        mockMvc.perform(post("/api/v1/contacts/" + priId + "/consent/revoke")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.consentStatus").value("REVOKED"))
                .andExpect(jsonPath("$.data.liveLocationSharingEligible").value(false));

        // 6. Concurrent duplicate contact creation (2 threads -> 1x 201, 1x 409)
        List<Integer> dupCodes = runConcurrent(2, () ->
                mockMvc.perform(post("/api/v1/contacts")
                                .header("Authorization", "Bearer " + ownerToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"fullName":"Sister","relationship":"SIBLING","phoneNumber":"+919876511111","priorityTier":"PRIMARY"}
                                        """))
                        .andReturn().getResponse().getStatus());
        assertEquals(1, dupCodes.stream().filter(c -> c == 201).count());
        assertEquals(1, dupCodes.stream().filter(c -> c == 409).count());

        // 7. Concurrent priority reordering on active contacts -> both succeed 200
        MvcResult listRes = mockMvc.perform(get("/api/v1/contacts")
                        .header("Authorization", "Bearer " + ownerToken))
                .andReturn();
        JsonNode arr = objectMapper.readTree(listRes.getResponse().getContentAsString()).path("data");
        List<UUID> ids = new ArrayList<>();
        for (JsonNode n : arr) {
            ids.add(UUID.fromString(n.path("id").asText()));
        }
        String reorderBody = objectMapper.writeValueAsString(
                java.util.Map.of("orderedContactIds", ids));

        List<Integer> reorderCodes = runConcurrent(2, () ->
                mockMvc.perform(patch("/api/v1/contacts/priorities")
                                .header("Authorization", "Bearer " + ownerToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(reorderBody))
                        .andReturn().getResponse().getStatus());
        assertEquals(2, reorderCodes.stream().filter(c -> c == 200).count());

        // 8. Delete secondary contact compacts cleanly
        mockMvc.perform(delete("/api/v1/contacts/" + secId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk());
    }

    private List<Integer> runConcurrent(int threads, CheckedIntSupplier task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return task.get();
            }));
        }
        ready.await();
        start.countDown();
        List<Integer> results = new ArrayList<>();
        for (Future<Integer> f : futures) {
            results.add(f.get());
        }
        pool.shutdown();
        return results;
    }

    @FunctionalInterface
    interface CheckedIntSupplier {
        int get() throws Exception;
    }
}
