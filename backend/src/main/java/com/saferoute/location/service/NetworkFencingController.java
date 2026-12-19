package com.saferoute.location.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.location.entity.LeaseState;
import com.saferoute.location.entity.WsEdgeLease;
import com.saferoute.location.entity.WsGatewayLease;
import com.saferoute.location.repository.WsEdgeLeaseRepository;
import com.saferoute.location.repository.WsGatewayLeaseRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;

/**
 * Independent L4/infrastructure Network-Fencing Controller.
 * Rejects local development fencing in production and fails closed on any
 * ambiguous or unavailable infrastructure response.
 */
@Service
public class NetworkFencingController {

    private static final Logger log = LoggerFactory.getLogger(NetworkFencingController.class);

    public interface InfrastructureFencingDriver {
        boolean withdrawIngressRoute(String nodeId, long fencingEpoch);
        boolean terminateNodeSockets(String nodeId, long fencingEpoch);
        boolean verifyZeroActiveSockets(String nodeId, long fencingEpoch);
    }

    private final WsGatewayLeaseRepository gatewayLeaseRepository;
    private final WsEdgeLeaseRepository edgeLeaseRepository;
    private final String driverMode;
    private final String appEnvironment;
    private final String controlPlaneUrl;
    private final String controlPlaneAuthToken;
    private volatile InfrastructureFencingDriver driver;

    public NetworkFencingController(
            WsGatewayLeaseRepository gatewayLeaseRepository,
            WsEdgeLeaseRepository edgeLeaseRepository,
            ObjectMapper objectMapper,
            @Value("${saferoute.fencing.driver:local}") String driverMode,
            @Value("${saferoute.environment:development}") String appEnvironment,
            @Value("${saferoute.fencing.control-plane-url:}") String controlPlaneUrl,
            @Value("${saferoute.fencing.auth-token:}") String controlPlaneAuthToken,
            @Value("${saferoute.fencing.timeout-ms:3000}") long timeoutMs) {
        this.gatewayLeaseRepository = gatewayLeaseRepository;
        this.edgeLeaseRepository = edgeLeaseRepository;
        this.driverMode = driverMode;
        this.appEnvironment = appEnvironment;
        this.controlPlaneUrl = controlPlaneUrl;
        this.controlPlaneAuthToken = controlPlaneAuthToken;
        if ("http".equalsIgnoreCase(driverMode)) {
            this.driver = new HttpInfrastructureFencingDriver(
                    controlPlaneUrl, controlPlaneAuthToken, timeoutMs, objectMapper);
        } else {
            this.driver = new LocalDevFencingDriver();
        }
    }

    @PostConstruct
    public void validateConfiguration() {
        if ("production".equalsIgnoreCase(appEnvironment)) {
            if (!"http".equalsIgnoreCase(driverMode)) {
                throw new IllegalStateException(
                        "Local fencing driver is forbidden in production; configure saferoute.fencing.driver=http");
            }
            if (controlPlaneUrl == null || controlPlaneUrl.isBlank()
                    || controlPlaneAuthToken == null || controlPlaneAuthToken.isBlank()) {
                throw new IllegalStateException(
                        "Production fencing requires saferoute.fencing.control-plane-url and auth-token");
            }
        }
    }

    public void setDriver(InfrastructureFencingDriver driver) {
        this.driver = driver;
    }

    @Transactional
    public LeaseState fenceGatewayIndependently(WsGatewayLease gw) {
        log.info("FENCING_REQUESTED targetType=GATEWAY nodeId={} fencingEpoch={}",
                gw.getGatewayId(), gw.getFencingEpoch());
        gw.setLeaseState(LeaseState.FENCING_IN_PROGRESS);
        gw.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        gatewayLeaseRepository.save(gw);

        log.info("INFRASTRUCTURE_OP_SUBMITTED op=WITHDRAW_ROUTE targetType=GATEWAY nodeId={} fencingEpoch={}",
                gw.getGatewayId(), gw.getFencingEpoch());
        if (!driver.withdrawIngressRoute(gw.getGatewayId(), gw.getFencingEpoch())) {
            gw.setLeaseState(LeaseState.UNKNOWN);
            gatewayLeaseRepository.save(gw);
            log.warn("FENCING_UNRESOLVED reason=ROUTE_WITHDRAW_FAILED nodeId={} ackWithheld=true", gw.getGatewayId());
            return LeaseState.UNKNOWN;
        }
        gw.setLeaseState(LeaseState.FORWARDING_DISABLED);
        gatewayLeaseRepository.save(gw);

        log.info("INFRASTRUCTURE_OP_SUBMITTED op=TERMINATE_SOCKETS targetType=GATEWAY nodeId={} fencingEpoch={}",
                gw.getGatewayId(), gw.getFencingEpoch());
        if (!driver.terminateNodeSockets(gw.getGatewayId(), gw.getFencingEpoch())
                || !driver.verifyZeroActiveSockets(gw.getGatewayId(), gw.getFencingEpoch())) {
            gw.setLeaseState(LeaseState.UNKNOWN);
            gatewayLeaseRepository.save(gw);
            log.warn("TERMINATION_AMBIGUOUS_OR_FAILED nodeId={} state=UNKNOWN ackWithheld=true", gw.getGatewayId());
            return LeaseState.UNKNOWN;
        }
        gw.setLeaseState(LeaseState.FENCED);
        gatewayLeaseRepository.save(gw);
        log.info("TERMINATION_VERIFIED targetType=GATEWAY nodeId={} fencingEpoch={} state=FENCED",
                gw.getGatewayId(), gw.getFencingEpoch());
        return LeaseState.FENCED;
    }

    @Transactional
    public LeaseState fenceEdgeIndependently(WsEdgeLease edge) {
        log.info("FENCING_REQUESTED targetType=EDGE nodeId={} fencingEpoch={}",
                edge.getEdgeId(), edge.getFencingEpoch());
        edge.setLeaseState(LeaseState.FENCING_IN_PROGRESS);
        edge.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        edgeLeaseRepository.save(edge);

        log.info("INFRASTRUCTURE_OP_SUBMITTED op=WITHDRAW_ROUTE targetType=EDGE nodeId={} fencingEpoch={}",
                edge.getEdgeId(), edge.getFencingEpoch());
        if (!driver.withdrawIngressRoute(edge.getEdgeId(), edge.getFencingEpoch())) {
            edge.setLeaseState(LeaseState.UNKNOWN);
            edgeLeaseRepository.save(edge);
            log.warn("FENCING_UNRESOLVED reason=ROUTE_WITHDRAW_FAILED nodeId={} ackWithheld=true", edge.getEdgeId());
            return LeaseState.UNKNOWN;
        }
        edge.setRoutePresent(false);
        edge.setLeaseState(LeaseState.FORWARDING_DISABLED);
        edgeLeaseRepository.save(edge);

        log.info("INFRASTRUCTURE_OP_SUBMITTED op=TERMINATE_SOCKETS targetType=EDGE nodeId={} fencingEpoch={}",
                edge.getEdgeId(), edge.getFencingEpoch());
        if (!driver.terminateNodeSockets(edge.getEdgeId(), edge.getFencingEpoch())
                || !driver.verifyZeroActiveSockets(edge.getEdgeId(), edge.getFencingEpoch())) {
            edge.setLeaseState(LeaseState.UNKNOWN);
            edgeLeaseRepository.save(edge);
            log.warn("TERMINATION_AMBIGUOUS_OR_FAILED nodeId={} state=UNKNOWN ackWithheld=true", edge.getEdgeId());
            return LeaseState.UNKNOWN;
        }
        edge.setActiveConnections(0);
        edge.setLeaseState(LeaseState.FENCED);
        edgeLeaseRepository.save(edge);
        log.info("TERMINATION_VERIFIED targetType=EDGE nodeId={} fencingEpoch={} state=FENCED",
                edge.getEdgeId(), edge.getFencingEpoch());
        return LeaseState.FENCED;
    }

    /**
     * Production HTTP adapter calling an external L4/LB network-fencing control plane.
     * Fails closed on any timeout, 5xx, non-2xx, or ambiguous JSON payload.
     */
    public static class HttpInfrastructureFencingDriver implements InfrastructureFencingDriver {
        private final String baseUrl;
        private final String authToken;
        private final long timeoutMs;
        private final ObjectMapper objectMapper;
        private final HttpClient httpClient;

        public HttpInfrastructureFencingDriver(
                String baseUrl,
                String authToken,
                long timeoutMs,
                ObjectMapper objectMapper) {
            this.baseUrl = baseUrl != null && baseUrl.endsWith("/")
                    ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
            this.authToken = authToken;
            this.timeoutMs = Math.max(500L, timeoutMs);
            this.objectMapper = objectMapper;
            this.httpClient = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(this.timeoutMs))
                    .build();
        }

        @Override
        public boolean withdrawIngressRoute(String nodeId, long fencingEpoch) {
            return invoke("/v1/fencing/withdraw-route", nodeId, fencingEpoch, "routeWithdrawn");
        }

        @Override
        public boolean terminateNodeSockets(String nodeId, long fencingEpoch) {
            return invoke("/v1/fencing/terminate-sockets", nodeId, fencingEpoch, "socketsTerminated");
        }

        @Override
        public boolean verifyZeroActiveSockets(String nodeId, long fencingEpoch) {
            return invoke("/v1/fencing/verify-zero-sockets", nodeId, fencingEpoch, "zeroActiveSockets");
        }

        private boolean invoke(String path, String nodeId, long fencingEpoch, String requiredBoolField) {
            if (baseUrl == null || baseUrl.isBlank()) {
                return false;
            }
            String correlationId = java.util.UUID.randomUUID().toString();
            for (int attempt = 1; attempt <= 2; attempt++) {
                try {
                    String body = objectMapper.writeValueAsString(Map.of(
                            "nodeId", nodeId,
                            "fencingEpoch", fencingEpoch
                    ));
                    HttpRequest req = HttpRequest.newBuilder()
                            .uri(URI.create(baseUrl + path))
                            .timeout(Duration.ofMillis(timeoutMs))
                            .header("Content-Type", "application/json")
                            .header("Authorization", "Bearer " + (authToken == null ? "" : authToken))
                            .header("X-Correlation-Id", correlationId)
                            .POST(HttpRequest.BodyPublishers.ofString(body))
                            .build();
                    HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                    if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                        JsonNode node = objectMapper.readTree(resp.body());
                        return node.path(requiredBoolField).asBoolean(false);
                    }
                    if (resp.statusCode() < 500 || attempt == 2) {
                        return false;
                    }
                } catch (Exception ex) {
                    if (attempt == 2) {
                        return false; // Fail closed on timeout, connection failure, or malformed response
                    }
                }
            }
            return false;
        }
    }

    /**
     * Development/test-only local driver. Rejected at startup in production.
     */
    private static class LocalDevFencingDriver implements InfrastructureFencingDriver {
        @Override
        public boolean withdrawIngressRoute(String nodeId, long fencingEpoch) {
            return true;
        }

        @Override
        public boolean terminateNodeSockets(String nodeId, long fencingEpoch) {
            return true;
        }

        @Override
        public boolean verifyZeroActiveSockets(String nodeId, long fencingEpoch) {
            return true;
        }
    }
}
