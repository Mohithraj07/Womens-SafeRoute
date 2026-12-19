package com.saferoute.location.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "ws_edge_leases")
public class WsEdgeLease {

    @Id
    @Column(name = "edge_id", length = 128)
    private String edgeId;

    @Column(name = "fencing_epoch", nullable = false)
    private long fencingEpoch;

    @Enumerated(EnumType.STRING)
    @Column(name = "lease_state", nullable = false, length = 32)
    private LeaseState leaseState = LeaseState.REGISTERING;

    @Column(name = "lease_expires_at", nullable = false)
    private OffsetDateTime leaseExpiresAt;

    @Column(name = "min_required_event_id", nullable = false)
    private long minRequiredEventId;

    @Column(name = "ack_revocation_event_id", nullable = false)
    private long ackRevocationEventId;

    @Column(name = "active_connections", nullable = false)
    private int activeConnections;

    @Column(name = "route_present", nullable = false)
    private boolean routePresent;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC);

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now(ZoneOffset.UTC);

    public String getEdgeId() { return edgeId; }
    public void setEdgeId(String edgeId) { this.edgeId = edgeId; }
    public long getFencingEpoch() { return fencingEpoch; }
    public void setFencingEpoch(long fencingEpoch) { this.fencingEpoch = fencingEpoch; }
    public LeaseState getLeaseState() { return leaseState; }
    public void setLeaseState(LeaseState leaseState) { this.leaseState = leaseState; }
    public OffsetDateTime getLeaseExpiresAt() { return leaseExpiresAt; }
    public void setLeaseExpiresAt(OffsetDateTime leaseExpiresAt) { this.leaseExpiresAt = leaseExpiresAt; }
    public long getMinRequiredEventId() { return minRequiredEventId; }
    public void setMinRequiredEventId(long minRequiredEventId) { this.minRequiredEventId = minRequiredEventId; }
    public long getAckRevocationEventId() { return ackRevocationEventId; }
    public void setAckRevocationEventId(long ackRevocationEventId) { this.ackRevocationEventId = ackRevocationEventId; }
    public int getActiveConnections() { return activeConnections; }
    public void setActiveConnections(int activeConnections) { this.activeConnections = activeConnections; }
    public boolean isRoutePresent() { return routePresent; }
    public void setRoutePresent(boolean routePresent) { this.routePresent = routePresent; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
