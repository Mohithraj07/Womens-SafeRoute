package com.saferoute.phase3;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.audit.entity.AuditPseudonymAccessLog;
import com.saferoute.audit.entity.AuditPseudonymKey;
import com.saferoute.audit.entity.RecipientAccessAuditLog;
import com.saferoute.audit.repository.AuditPseudonymAccessLogRepository;
import com.saferoute.audit.repository.AuditPseudonymKeyRepository;
import com.saferoute.audit.repository.RecipientAccessAuditLogRepository;
import com.saferoute.audit.service.AuditPseudonymizationService;
import com.saferoute.auth.service.RateLimitService;
import com.saferoute.common.exception.ServiceUnavailableException;
import com.saferoute.common.security.ClientIpResolver;
import com.saferoute.contacts.entity.ConsentStatus;
import com.saferoute.contacts.entity.EmergencyContact;
import com.saferoute.contacts.entity.PriorityTier;
import com.saferoute.contacts.entity.VerificationStatus;
import com.saferoute.contacts.repository.EmergencyContactRepository;
import com.saferoute.location.entity.LeaseState;
import com.saferoute.location.entity.LocationShare;
import com.saferoute.location.entity.WsGatewayLease;
import com.saferoute.location.repository.WsEdgeLeaseRepository;
import com.saferoute.location.repository.WsGatewayLeaseRepository;
import com.saferoute.location.service.GatewayAndEdgeRegistrationService;
import com.saferoute.location.service.NetworkFencingController;
import com.saferoute.location.service.RecipientWebSocketHandshakeInterceptor;
import com.saferoute.location.service.RevocationBarrierService;
import com.saferoute.users.entity.User;
import com.saferoute.users.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.socket.WebSocketHandler;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class Phase3RemediationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("saferoute_p3_rem_test")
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

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private EmergencyContactRepository contactRepository;
    @Autowired private WsGatewayLeaseRepository gatewayLeaseRepository;
    @Autowired private WsEdgeLeaseRepository edgeLeaseRepository;
    @Autowired private GatewayAndEdgeRegistrationService registrationService;
    @Autowired private RevocationBarrierService revocationBarrierService;
    @Autowired private RecipientWebSocketHandshakeInterceptor handshakeInterceptor;
    @Autowired private AuditPseudonymizationService auditService;
    @Autowired private AuditPseudonymKeyRepository auditKeyRepository;
    @Autowired private AuditPseudonymAccessLogRepository auditAccessLogRepository;
    @Autowired private RecipientAccessAuditLogRepository recipientAuditLogRepository;

    @Test
    void proxySpoofingProtectionAndProductionFailClosedRateLimiter() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.1");

        MockHttpServletRequest untrustedReq = new MockHttpServletRequest();
        untrustedReq.setRemoteAddr("198.51.100.25");
        untrustedReq.addHeader("X-Forwarded-For", "1.2.3.4");
        assertEquals("198.51.100.25", resolver.resolveClientIp(untrustedReq));

        MockHttpServletRequest trustedReq = new MockHttpServletRequest();
        trustedReq.setRemoteAddr("10.0.0.1");
        trustedReq.addHeader("X-Forwarded-For", "203.0.113.9, 10.0.0.1");
        assertEquals("203.0.113.9", resolver.resolveClientIp(trustedReq));

        RateLimitService prodLimiter = new RateLimitService(null, "production");
        assertThrows(ServiceUnavailableException.class,
                () -> prodLimiter.checkAndIncrementStrict("test:key", 5, Duration.ofMinutes(1)));
    }

    @Test
    void recipientAuthRateLimitingEnforcesRetryAfterWithoutEnumeration() throws Exception {
        for (int i = 0; i < 10; i++) {
            mockMvc.perform(post("/api/v1/recipient-auth/challenge")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"activationToken\":\"unknown-token-scope-1\"}"))
                    .andExpect(status().isNotFound());
        }
        // 11th request hits token-scope limit -> 429 with Retry-After
        mockMvc.perform(post("/api/v1/recipient-auth/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activationToken\":\"unknown-token-scope-1\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));

        // Different token scope remains independent
        mockMvc.perform(post("/api/v1/recipient-auth/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activationToken\":\"unknown-token-scope-2\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void productionFencingConfigValidationAndRemoteAckIsolation() {
        NetworkFencingController localInProd = new NetworkFencingController(
                gatewayLeaseRepository, edgeLeaseRepository, objectMapper,
                "local", "production", "", "", 3000);
        assertThrows(IllegalStateException.class, localInProd::validateConfiguration);

        NetworkFencingController missingUrlInProd = new NetworkFencingController(
                gatewayLeaseRepository, edgeLeaseRepository, objectMapper,
                "http", "production", "", "", 3000);
        assertThrows(IllegalStateException.class, missingUrlInProd::validateConfiguration);

        // Remote ACTIVE peer without ACK blocks barrier completion (never manufactured locally)
        WsGatewayLease remoteGw = registrationService.registerGateway("remote-gw-1", 50L);
        registrationService.activateGateway("remote-gw-1", 50L, 0L);

        RevocationBarrierService.RevocationResult pending = revocationBarrierService.revokeShare(UUID.randomUUID());
        assertFalse(pending.barrierSatisfied());
        assertEquals(LocationShare.RevocationState.REVOKING, pending.finalState());

        // Wrong peer secret rejected
        assertFalse(revocationBarrierService.recordAuthenticatedPeerAck(
                "GATEWAY", "remote-gw-1", 50L, pending.eventId(), "wrong-secret"));

        // Valid peer secret & matching fencing_epoch accepted
        assertTrue(revocationBarrierService.recordAuthenticatedPeerAck(
                "GATEWAY", "remote-gw-1", 50L, pending.eventId(), "dev-only-peer-ack-secret-32-bytes!"));

        // Clean up remote-gw-1 to FENCED so subsequent tests aren't blocked
        WsGatewayLease updated = gatewayLeaseRepository.findById("remote-gw-1").orElseThrow();
        updated.setLeaseState(LeaseState.FENCED);
        gatewayLeaseRepository.save(updated);
    }

    @Test
    void singleUseWsTicketAndAuditKeyLifecycle() throws Exception {
        // 1. Register owner, create contact, journey, share, activate recipient
        String ownerToken = registerAndLogin("rem-owner@example.com", "+919844445566");
        User owner = userRepository.findByNormalizedEmail("rem-owner@example.com").orElseThrow();

        EmergencyContact contact = new EmergencyContact();
        contact.setOwnerUserId(owner.getId());
        contact.setFullName("Rem Contact");
        contact.setRelationship("Mother");
        contact.setPhoneNumber("+919855556677");
        contact.setNormalizedPhoneNumber("+919855556677");
        contact.setPriorityTier(PriorityTier.PRIMARY);
        contact.setPriorityOrder(1);
        contact.setVerificationStatus(VerificationStatus.VERIFIED);
        contact.setConsentStatus(ConsentStatus.ACCEPTED);
        contact.setActive(true);
        contact = contactRepository.save(contact);

        MvcResult planRes = mockMvc.perform(post("/api/v1/journeys")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originLat\":12.97,\"originLng\":77.59,\"destinationLat\":12.98,\"destinationLng\":77.60,\"profile\":\"foot\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String journeyId = objectMapper.readTree(planRes.getResponse().getContentAsString())
                .path("data").path("journey").path("id").asText();

        MvcResult shareRes = mockMvc.perform(post("/api/v1/journeys/" + journeyId + "/shares")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contactId\":\"" + contact.getId() + "\",\"durationHours\":2}"))
                .andExpect(status().isCreated())
                .andReturn();
        String activationToken = objectMapper.readTree(shareRes.getResponse().getContentAsString())
                .path("data").path("activationToken").asText();

        MvcResult chRes = mockMvc.perform(post("/api/v1/recipient-auth/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activationToken\":\"" + activationToken + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String devOtp = objectMapper.readTree(chRes.getResponse().getContentAsString())
                .path("data").path("devOtp").asText();

        MvcResult actRes = mockMvc.perform(post("/api/v1/recipient-auth/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activationToken\":\"" + activationToken + "\",\"otp\":\"" + devOtp + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String recipientJwt = objectMapper.readTree(actRes.getResponse().getContentAsString())
                .path("data").path("recipientAccessToken").asText();

        // 2. Issue single-use WS ticket & verify handshake + replay rejection
        MvcResult ticketRes = mockMvc.perform(post("/api/v1/recipient/ws-ticket")
                        .header("Authorization", "Bearer " + recipientJwt))
                .andExpect(status().isOk())
                .andReturn();
        String wsTicket = objectMapper.readTree(ticketRes.getResponse().getContentAsString())
                .path("data").path("ticket").asText();

        ServerHttpRequest req = mock(ServerHttpRequest.class);
        ServerHttpResponse resp = mock(ServerHttpResponse.class);
        HttpHeaders headers = new HttpHeaders();
        headers.add("Sec-WebSocket-Protocol", "saferoute.v1, ticket." + wsTicket);
        when(req.getHeaders()).thenReturn(headers);
        Map<String, Object> attrs = new HashMap<>();

        assertTrue(handshakeInterceptor.beforeHandshake(req, resp, mock(WebSocketHandler.class), attrs));
        assertFalse(handshakeInterceptor.beforeHandshake(req, resp, mock(WebSocketHandler.class), new HashMap<>()));

        // 3. Audit key lifecycle, unauthorized access logging, and destruction
        AuditPseudonymKey key1 = auditService.registerAndActivateKey("k-rot-1", "secret-key-1-32-bytes-long-pad!!".getBytes(StandardCharsets.UTF_8));
        assertTrue(key1.isActive());
        auditService.pseudonymizeUserAuditRecords(owner.getId());
        List<RecipientAccessAuditLog> ownerLogs = recipientAuditLogRepository.findAll();
        UUID sampleAuditId = ownerLogs.get(0).getId();

        // Unauthorized attempt throws & persists DENIED access log
        assertThrows(AccessDeniedException.class, () ->
                auditService.reidentifyWithAuthorization(
                        sampleAuditId, owner.getId(), false, "PROC-1", "Unauthorized test", "corr-1"));

        // Rotate key, destroy old key, verify destroyed key is unavailable
        auditService.rotateKey("k-rot-2", "secret-key-2-32-bytes-long-pad!!".getBytes(StandardCharsets.UTF_8), owner.getId(), "corr-2");
        assertThrows(IllegalStateException.class, () -> auditService.destroyKey("k-rot-2", owner.getId(), "corr-3"));
        AuditPseudonymKey destroyed = auditService.destroyKey("k-rot-1", owner.getId(), "corr-4");
        assertNotNull(destroyed.getDestroyedAt());

        List<AuditPseudonymAccessLog> accessLogs = auditAccessLogRepository.findByActorIdOrderByAccessedAtDesc(owner.getId());
        assertTrue(accessLogs.stream().anyMatch(l -> "DENIED".equals(l.getAuthorizationDecision())));
        assertTrue(accessLogs.stream().anyMatch(l -> "KEY_DESTROY".equals(l.getOperationType())));
    }

    private String registerAndLogin(String email, String phone) throws Exception {
        String regJson = """
                {
                  "fullName": "Rem Owner",
                  "email": "%s",
                  "mobileNumber": "%s",
                  "password": "StrongPass@2026!",
                  "termsAccepted": true
                }
                """.formatted(email, phone);
        MvcResult regRes = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(regJson))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode regNode = objectMapper.readTree(regRes.getResponse().getContentAsString()).path("data");
        String otp = regNode.path("devOtp").asText();
        String destination = regNode.path("otpDestination").asText();

        mockMvc.perform(post("/api/v1/auth/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destination\":\"" + destination + "\",\"otp\":\"" + otp + "\",\"purpose\":\"REGISTRATION\"}"))
                .andExpect(status().isOk());

        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + email + "\",\"password\":\"StrongPass@2026!\",\"clientType\":\"MOBILE\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();
    }
}
