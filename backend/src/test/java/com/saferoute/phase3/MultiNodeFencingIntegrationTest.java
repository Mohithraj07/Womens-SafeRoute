package com.saferoute.phase3;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.location.entity.LeaseState;
import com.saferoute.location.entity.LocationShare;
import com.saferoute.location.entity.WsGatewayLease;
import com.saferoute.location.repository.LocationShareRepository;
import com.saferoute.location.repository.WsGatewayLeaseRepository;
import com.saferoute.location.service.GatewayAndEdgeRegistrationService;
import com.saferoute.location.service.NetworkFencingController;
import com.saferoute.location.service.RevocationBarrierService;
import com.saferoute.location.service.TrackedRecipientSession;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
class MultiNodeFencingIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("saferoute_test")
            .withUsername("saferoute")
            .withPassword("saferoute_test_pwd");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired private GatewayAndEdgeRegistrationService registrationService;
    @Autowired private RevocationBarrierService revocationBarrierService;
    @Autowired private NetworkFencingController fencingController;
    @Autowired private WsGatewayLeaseRepository gatewayLeaseRepository;
    @Autowired private LocationShareRepository shareRepository;
    @Autowired private ObjectMapper objectMapper;

    private HttpServer fencingServer;
    private int fencingPort;

    @BeforeEach
    void setupServer() throws IOException {
        fencingServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fencingPort = fencingServer.getAddress().getPort();
        fencingServer.start();
    }

    @AfterEach
    void stopServer() {
        fencingServer.stop(0);
    }

    @Test
    void twoNodeFencingHandlesLostAckStaleEpochAndControlPlaneFailure() {
        AtomicInteger withdrawCalls = new AtomicInteger();
        AtomicInteger terminateCalls = new AtomicInteger();
        AtomicInteger verifyCalls = new AtomicInteger();
        AtomicBoolean failFencing = new AtomicBoolean(false);

        fencingServer.createContext("/v1/fencing/withdraw-route", ex -> {
            withdrawCalls.incrementAndGet();
            if (failFencing.get()) {
                ex.sendResponseHeaders(500, 0);
                ex.close();
                return;
            }
            byte[] resp = "{\"routeWithdrawn\":true}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(resp); }
        });
        fencingServer.createContext("/v1/fencing/terminate-sockets", ex -> {
            terminateCalls.incrementAndGet();
            byte[] resp = "{\"socketsTerminated\":true}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(resp); }
        });
        fencingServer.createContext("/v1/fencing/verify-zero-sockets", ex -> {
            verifyCalls.incrementAndGet();
            byte[] resp = "{\"zeroActiveSockets\":true}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(resp); }
        });

        fencingController.setDriver(new NetworkFencingController.HttpInfrastructureFencingDriver(
                "http://127.0.0.1:" + fencingPort, "test-fencing-token", 1500L, objectMapper));

        // Node 1 & Node 2 register and activate
        String gw1 = "gw-node-1-" + UUID.randomUUID();
        String gw2 = "gw-node-2-" + UUID.randomUUID();
        WsGatewayLease l1 = registrationService.registerGateway(gw1, 10L);
        WsGatewayLease l2 = registrationService.registerGateway(gw2, 20L);
        assertThat(registrationService.activateGateway(gw1, 10L, l1.getAckRevocationEventId())).isTrue();
        assertThat(registrationService.activateGateway(gw2, 20L, l2.getAckRevocationEventId())).isTrue();

        // Stale fencing epoch ACK is rejected even with valid secret
        assertThat(revocationBarrierService.recordAuthenticatedPeerAck(
                "GATEWAY", gw2, 19L, 999L, "dev-only-peer-ack-secret-32-bytes!")).isFalse();

        // Simulate expired lease on gw2 (does NOT prove socket termination)
        WsGatewayLease stored2 = gatewayLeaseRepository.findById(gw2).orElseThrow();
        stored2.setLeaseExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(30));
        gatewayLeaseRepository.save(stored2);

        // Control-plane failure -> fails closed (UNKNOWN, ACK withheld)
        failFencing.set(true);
        assertThat(fencingController.fenceGatewayIndependently(stored2)).isEqualTo(LeaseState.UNKNOWN);

        // Control-plane recovers -> withdraws route, terminates sockets, verifies zero sockets -> FENCED
        failFencing.set(false);
        assertThat(fencingController.fenceGatewayIndependently(stored2)).isEqualTo(LeaseState.FENCED);
        assertThat(withdrawCalls.get()).isGreaterThanOrEqualTo(2);
        assertThat(terminateCalls.get()).isGreaterThanOrEqualTo(1);
        assertThat(verifyCalls.get()).isGreaterThanOrEqualTo(1);

        // Node 2 restarts with new epoch (21L) and activates cleanly
        WsGatewayLease restarted2 = registrationService.registerGateway(gw2, 21L);
        assertThat(registrationService.activateGateway(gw2, 21L, restarted2.getAckRevocationEventId())).isTrue();
    }
}
