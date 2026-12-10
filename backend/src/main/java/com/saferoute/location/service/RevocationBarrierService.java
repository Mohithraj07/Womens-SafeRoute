package com.saferoute.location.service;

import com.saferoute.contacts.service.ContactConsentRevokedEvent;
import com.saferoute.location.entity.LeaseState;
import com.saferoute.location.entity.LocationShare;
import com.saferoute.location.entity.RecipientAccessSession;
import com.saferoute.location.entity.RevocationEvent;
import com.saferoute.location.entity.RevocationWatermark;
import com.saferoute.location.entity.WsEdgeLease;
import com.saferoute.location.entity.WsGatewayLease;
import com.saferoute.location.repository.LocationShareRepository;
import com.saferoute.location.repository.RecipientAccessSessionRepository;
import com.saferoute.location.repository.RevocationEventRepository;
import com.saferoute.location.repository.RevocationWatermarkRepository;
import com.saferoute.location.repository.WsEdgeLeaseRepository;
import com.saferoute.location.repository.WsGatewayLeaseRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/**
 * Coordinates durable revocation commits, local WebSocket session barrier shutdown,
 * authenticated remote peer ACKs, and independent network fencing across all non-FENCED nodes.
 * Never manufactures remote acknowledgements locally.
 */
@Service
public class RevocationBarrierService {

    private static final Logger log = LoggerFactory.getLogger(RevocationBarrierService.class);

    private final RevocationWatermarkRepository watermarkRepository;
    private final RevocationEventRepository eventRepository;
    private final LocationShareRepository shareRepository;
    private final RecipientAccessSessionRepository sessionRepository;
    private final WsGatewayLeaseRepository gatewayLeaseRepository;
    private final WsEdgeLeaseRepository edgeLeaseRepository;
    private final RecipientWebSocketRegistry webSocketRegistry;
    private final NetworkFencingController fencingController;
    private final TransactionTemplate txTemplate;
    private final String localNodeId;
    private final String peerAckSecret;

    public RevocationBarrierService(
            RevocationWatermarkRepository watermarkRepository,
            RevocationEventRepository eventRepository,
            LocationShareRepository shareRepository,
            RecipientAccessSessionRepository sessionRepository,
            WsGatewayLeaseRepository gatewayLeaseRepository,
            WsEdgeLeaseRepository edgeLeaseRepository,
            RecipientWebSocketRegistry webSocketRegistry,
            NetworkFencingController fencingController,
            PlatformTransactionManager txManager,
            @Value("${saferoute.fencing.local-node-id:local-monolith-1}") String localNodeId,
            @Value("${saferoute.fencing.peer-ack-secret:dev-only-peer-ack-secret-32-bytes!}") String peerAckSecret) {
        this.watermarkRepository = watermarkRepository;
        this.eventRepository = eventRepository;
        this.shareRepository = shareRepository;
        this.sessionRepository = sessionRepository;
        this.gatewayLeaseRepository = gatewayLeaseRepository;
        this.edgeLeaseRepository = edgeLeaseRepository;
        this.webSocketRegistry = webSocketRegistry;
        this.fencingController = fencingController;
        this.txTemplate = new TransactionTemplate(txManager);
        this.localNodeId = localNodeId;
        if (peerAckSecret == null || peerAckSecret.isBlank()
                || peerAckSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("Fencing peer ACK secret must be at least 32 bytes");
        }
        this.peerAckSecret = peerAckSecret;
    }

    public record RevocationResult(long eventId, LocationShare.RevocationState finalState, boolean barrierSatisfied) {}

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onContactConsentRevoked(ContactConsentRevokedEvent event) {
        List<LocationShare> active = shareRepository.findByContactIdAndRevocationState(
                event.contactId(), LocationShare.RevocationState.ACTIVE);
        for (LocationShare share : active) {
            revokeShare(share.getId());
        }
    }

    /**
     * Authenticated remote peer acknowledgement for a specific fencing_epoch and revocation_event_id.
     * Validates peer token and generation independently without ever comparing the two counters.
     */
    @Transactional
    public boolean recordAuthenticatedPeerAck(
            String nodeType,
            String nodeId,
            long presentedFencingEpoch,
            long ackRevocationEventId,
            String presentedPeerSecret) {
        if (presentedPeerSecret == null || !MessageDigest.isEqual(
                peerAckSecret.getBytes(StandardCharsets.UTF_8),
                presentedPeerSecret.getBytes(StandardCharsets.UTF_8))) {
            return false;
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if ("GATEWAY".equalsIgnoreCase(nodeType)) {
            WsGatewayLease gw = gatewayLeaseRepository.findById(nodeId).orElse(null);
            if (gw == null || gw.getLeaseState() != LeaseState.ACTIVE
                    || gw.getFencingEpoch() != presentedFencingEpoch
                    || !gw.getLeaseExpiresAt().isAfter(now)) {
                return false;
            }
            if (ackRevocationEventId > gw.getAckRevocationEventId()) {
                gw.setAckRevocationEventId(ackRevocationEventId);
                gw.setUpdatedAt(now);
                gatewayLeaseRepository.save(gw);
            }
            return true;
        } else if ("EDGE".equalsIgnoreCase(nodeType)) {
            WsEdgeLease edge = edgeLeaseRepository.findById(nodeId).orElse(null);
            if (edge == null || edge.getLeaseState() != LeaseState.ACTIVE
                    || edge.getFencingEpoch() != presentedFencingEpoch
                    || !edge.getLeaseExpiresAt().isAfter(now)) {
                return false;
            }
            if (ackRevocationEventId > edge.getAckRevocationEventId()) {
                edge.setAckRevocationEventId(ackRevocationEventId);
                edge.setUpdatedAt(now);
                edgeLeaseRepository.save(edge);
            }
            return true;
        }
        return false;
    }

    public RevocationResult revokeShare(UUID shareId) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        record CommitSnapshot(long eventId, List<WsGatewayLease> gateways, List<WsEdgeLease> edges) {}

        CommitSnapshot snapshot = txTemplate.execute(status -> {
            RevocationWatermark watermark = watermarkRepository.findSingletonForUpdate()
                    .orElseThrow(() -> new IllegalStateException("Revocation watermark missing"));

            LocationShare share = shareRepository.findById(shareId).orElse(null);
            if (share != null && share.getRevocationState() != LocationShare.RevocationState.REVOKED) {
                share.setRevocationState(LocationShare.RevocationState.REVOKING);
                share.setAuthVersion(share.getAuthVersion() + 1);
                share.setRevokedAt(now);
                shareRepository.save(share);
            }

            List<RecipientAccessSession> sessions = sessionRepository.findByShareIdAndRevocationState(
                    shareId, LocationShare.RevocationState.ACTIVE);
            for (RecipientAccessSession s : sessions) {
                s.setRevocationState(LocationShare.RevocationState.REVOKING);
                s.setAuthVersion(s.getAuthVersion() + 1);
                s.setRevokedAt(now);
                sessionRepository.save(s);
            }

            RevocationEvent event = new RevocationEvent();
            event.setTargetType("SHARE");
            event.setTargetId(shareId);
            event.setNewAuthVersion(share != null ? share.getAuthVersion() : 1L);
            RevocationEvent savedEvent = eventRepository.save(event);

            watermark.setCurrentEventId(savedEvent.getEventId());
            watermark.setUpdatedAt(now);
            watermarkRepository.save(watermark);

            List<WsGatewayLease> nonFencedGateways = gatewayLeaseRepository.findByLeaseStateNot(LeaseState.FENCED);
            List<WsEdgeLease> nonFencedEdges = edgeLeaseRepository.findByLeaseStateNot(LeaseState.FENCED);
            return new CommitSnapshot(savedEvent.getEventId(), nonFencedGateways, nonFencedEdges);
        });

        if (snapshot == null) {
            return new RevocationResult(0L, LocationShare.RevocationState.REVOKING, false);
        }

        boolean localClosed = webSocketRegistry.shutdownAndVerifyZeroPendingForShare(shareId);
        if (!localClosed) {
            log.warn("ACK_WITHHELD reason=LOCAL_WS_UNRESOLVED shareId={} eventId={}", shareId, snapshot.eventId());
            return new RevocationResult(snapshot.eventId(), LocationShare.RevocationState.REVOKING, false);
        }

        boolean allBarriersVerified = true;
        for (WsGatewayLease gw : snapshot.gateways()) {
            boolean isActiveUnexpired = gw.getLeaseState() == LeaseState.ACTIVE && gw.getLeaseExpiresAt().isAfter(now);
            if (isActiveUnexpired && gw.getAckRevocationEventId() >= snapshot.eventId()) {
                continue;
            }
            if (isActiveUnexpired && gw.getGatewayId().equals(localNodeId)) {
                gw.setAckRevocationEventId(snapshot.eventId());
                gatewayLeaseRepository.save(gw);
            } else if (isActiveUnexpired) {
                // Remote active peer has not yet sent an authenticated ACK for this revocation_event_id
                log.info("ACK_WITHHELD reason=REMOTE_GATEWAY_ACK_PENDING gatewayId={} eventId={}",
                        gw.getGatewayId(), snapshot.eventId());
                allBarriersVerified = false;
            } else {
                LeaseState fenced = fencingController.fenceGatewayIndependently(gw);
                if (fenced != LeaseState.FENCED) {
                    allBarriersVerified = false;
                }
            }
        }

        for (WsEdgeLease edge : snapshot.edges()) {
            boolean isActiveUnexpired = edge.getLeaseState() == LeaseState.ACTIVE && edge.getLeaseExpiresAt().isAfter(now);
            if (isActiveUnexpired && edge.getAckRevocationEventId() >= snapshot.eventId()) {
                continue;
            }
            if (isActiveUnexpired && edge.getEdgeId().equals(localNodeId)) {
                edge.setAckRevocationEventId(snapshot.eventId());
                edgeLeaseRepository.save(edge);
            } else if (isActiveUnexpired) {
                log.info("ACK_WITHHELD reason=REMOTE_EDGE_ACK_PENDING edgeId={} eventId={}",
                        edge.getEdgeId(), snapshot.eventId());
                allBarriersVerified = false;
            } else {
                LeaseState fenced = fencingController.fenceEdgeIndependently(edge);
                if (fenced != LeaseState.FENCED) {
                    allBarriersVerified = false;
                }
            }
        }

        if (allBarriersVerified) {
            txTemplate.executeWithoutResult(status -> {
                shareRepository.findById(shareId).ifPresent(share -> {
                    share.setRevocationState(LocationShare.RevocationState.REVOKED);
                    shareRepository.save(share);
                });
                sessionRepository.findByShareIdAndRevocationState(shareId, LocationShare.RevocationState.REVOKING)
                        .forEach(s -> {
                            s.setRevocationState(LocationShare.RevocationState.REVOKED);
                            sessionRepository.save(s);
                        });
            });
            return new RevocationResult(snapshot.eventId(), LocationShare.RevocationState.REVOKED, true);
        }

        return new RevocationResult(snapshot.eventId(), LocationShare.RevocationState.REVOKING, false);
    }
}
