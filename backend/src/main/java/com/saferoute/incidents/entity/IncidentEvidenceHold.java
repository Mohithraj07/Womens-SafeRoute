package com.saferoute.incidents.entity;

import com.saferoute.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "incident_evidence_holds")
public class IncidentEvidenceHold extends BaseEntity {

    @Column(name = "journey_id", nullable = false)
    private UUID journeyId;

    @Column(name = "owner_user_id", nullable = false)
    private UUID ownerUserId;

    @Column(name = "hold_type", nullable = false, length = 32)
    private String holdType;

    @Column(name = "reason", nullable = false, length = 255)
    private String reason;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "retain_until", nullable = false)
    private OffsetDateTime retainUntil;

    @Column(name = "released_at")
    private OffsetDateTime releasedAt;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    public UUID getJourneyId() { return journeyId; }
    public void setJourneyId(UUID journeyId) { this.journeyId = journeyId; }
    public UUID getOwnerUserId() { return ownerUserId; }
    public void setOwnerUserId(UUID ownerUserId) { this.ownerUserId = ownerUserId; }
    public String getHoldType() { return holdType; }
    public void setHoldType(String holdType) { this.holdType = holdType; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public OffsetDateTime getRetainUntil() { return retainUntil; }
    public void setRetainUntil(OffsetDateTime retainUntil) { this.retainUntil = retainUntil; }
    public OffsetDateTime getReleasedAt() { return releasedAt; }
    public void setReleasedAt(OffsetDateTime releasedAt) { this.releasedAt = releasedAt; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID createdBy) { this.createdBy = createdBy; }
}
