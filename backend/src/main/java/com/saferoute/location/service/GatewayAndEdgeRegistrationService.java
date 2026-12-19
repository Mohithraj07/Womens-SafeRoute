package com.saferoute.location.service;

import com.saferoute.location.entity.LeaseState;
import com.saferoute.location.entity.RevocationWatermark;
import com.saferoute.location.entity.WsEdgeLease;
import com.saferoute.location.entity.WsGatewayLease;
import com.saferoute.location.repository.RevocationWatermarkRepository;
import com.saferoute.location.repository.WsEdgeLeaseRepository;
import com.saferoute.location.repository.WsGatewayLeaseRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Serializes gateway/edge registration and activation against revocation_watermark FOR UPDATE.
 * Enforces independent counter domains:
 * - Revocation ACK: ack_revocation_event_id >= required_revocation_event_id
 * - Registration generation: fencing_epoch == current_registered_fencing_epoch AND lease_state == ACTIVE
 * Never compares revocation_event_id and fencing_epoch against each other.
 */
@Service
public class GatewayAndEdgeRegistrationService {

    private final RevocationWatermarkRepository watermarkRepository;
    private final WsGatewayLeaseRepository gatewayLeaseRepository;
    private final WsEdgeLeaseRepository edgeLeaseRepository;

    public GatewayAndEdgeRegistrationService(
            RevocationWatermarkRepository watermarkRepository,
            WsGatewayLeaseRepository gatewayLeaseRepository,
            WsEdgeLeaseRepository edgeLeaseRepository) {
        this.watermarkRepository = watermarkRepository;
        this.gatewayLeaseRepository = gatewayLeaseRepository;
        this.edgeLeaseRepository = edgeLeaseRepository;
    }

    @Transactional
    public WsGatewayLease registerGateway(String gatewayId, long newFencingEpoch) {
        RevocationWatermark watermark = watermarkRepository.findSingletonForUpdate()
                .orElseThrow(() -> new IllegalStateException("Revocation watermark missing"));
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        WsGatewayLease gw = new WsGatewayLease();
        gw.setGatewayId(gatewayId);
        gw.setFencingEpoch(newFencingEpoch);
        gw.setLeaseState(LeaseState.REGISTERING);
        gw.setLeaseExpiresAt(now.plusSeconds(10));
        gw.setMinRequiredEventId(watermark.getCurrentEventId());
        gw.setAckRevocationEventId(0L);
        gw.setUpdatedAt(now);
        return gatewayLeaseRepository.save(gw);
    }

    @Transactional
    public boolean activateGateway(String gatewayId, long fencingEpoch, long loadedEventId) {
        RevocationWatermark watermark = watermarkRepository.findSingletonForUpdate()
                .orElseThrow(() -> new IllegalStateException("Revocation watermark missing"));
        WsGatewayLease gw = gatewayLeaseRepository.findById(gatewayId).orElse(null);
        if (gw == null
                || gw.getLeaseState() != LeaseState.REGISTERING
                || gw.getFencingEpoch() != fencingEpoch) {
            return false;
        }
        if (loadedEventId < watermark.getCurrentEventId()) {
            return false; // Stale watermark; must reload before activation
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        gw.setLeaseState(LeaseState.ACTIVE);
        gw.setLeaseExpiresAt(now.plusSeconds(10));
        gw.setAckRevocationEventId(loadedEventId);
        gw.setUpdatedAt(now);
        gatewayLeaseRepository.save(gw);
        return true;
    }

    @Transactional
    public WsEdgeLease registerEdge(String edgeId, long newFencingEpoch) {
        RevocationWatermark watermark = watermarkRepository.findSingletonForUpdate()
                .orElseThrow(() -> new IllegalStateException("Revocation watermark missing"));
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        WsEdgeLease edge = new WsEdgeLease();
        edge.setEdgeId(edgeId);
        edge.setFencingEpoch(newFencingEpoch);
        edge.setLeaseState(LeaseState.REGISTERING);
        edge.setLeaseExpiresAt(now.plusSeconds(5));
        edge.setMinRequiredEventId(watermark.getCurrentEventId());
        edge.setAckRevocationEventId(0L);
        edge.setRoutePresent(false);
        edge.setActiveConnections(0);
        edge.setUpdatedAt(now);
        return edgeLeaseRepository.save(edge);
    }

    @Transactional
    public boolean activateEdge(String edgeId, long fencingEpoch, long loadedEventId) {
        RevocationWatermark watermark = watermarkRepository.findSingletonForUpdate()
                .orElseThrow(() -> new IllegalStateException("Revocation watermark missing"));
        WsEdgeLease edge = edgeLeaseRepository.findById(edgeId).orElse(null);
        if (edge == null
                || edge.getLeaseState() != LeaseState.REGISTERING
                || edge.getFencingEpoch() != fencingEpoch) {
            return false;
        }
        if (loadedEventId < watermark.getCurrentEventId()) {
            return false;
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        edge.setLeaseState(LeaseState.ACTIVE);
        edge.setLeaseExpiresAt(now.plusSeconds(5));
        edge.setAckRevocationEventId(loadedEventId);
        edge.setRoutePresent(true);
        edge.setUpdatedAt(now);
        edgeLeaseRepository.save(edge);
        return true;
    }

    public boolean isGatewayAuthorized(String gatewayId, long presentedFencingEpoch, long requiredRevocationEventId) {
        WsGatewayLease gw = gatewayLeaseRepository.findById(gatewayId).orElse(null);
        if (gw == null) {
            return false;
        }
        return gw.getLeaseState() == LeaseState.ACTIVE
                && gw.getFencingEpoch() == presentedFencingEpoch
                && gw.getAckRevocationEventId() >= requiredRevocationEventId
                && gw.getLeaseExpiresAt().isAfter(OffsetDateTime.now(ZoneOffset.UTC));
    }

    public boolean isEdgeAuthorized(String edgeId, long presentedFencingEpoch, long requiredRevocationEventId) {
        WsEdgeLease edge = edgeLeaseRepository.findById(edgeId).orElse(null);
        if (edge == null) {
            return false;
        }
        return edge.getLeaseState() == LeaseState.ACTIVE
                && edge.getFencingEpoch() == presentedFencingEpoch
                && edge.getAckRevocationEventId() >= requiredRevocationEventId
                && edge.getLeaseExpiresAt().isAfter(OffsetDateTime.now(ZoneOffset.UTC));
    }
}
