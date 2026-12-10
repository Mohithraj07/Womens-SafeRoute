package com.saferoute.audit.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "recipient_access_audit_logs")
public class RecipientAccessAuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "share_id", nullable = false)
    private UUID shareId;

    @Column(name = "owner_user_ref", nullable = false, length = 128)
    private String ownerUserRef;

    @Column(name = "contact_ref", nullable = false, length = 128)
    private String contactRef;

    @Column(name = "pseudonymized", nullable = false)
    private boolean pseudonymized;

    @Column(name = "pseudonym_key_id", length = 64)
    private String pseudonymKeyId;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    @Column(name = "prev_record_hash", nullable = false, length = 128)
    private String prevRecordHash;

    @Column(name = "record_hash", nullable = false, length = 128)
    private String recordHash;

    @Column(name = "retain_until", nullable = false)
    private OffsetDateTime retainUntil;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC);

    public UUID getId() { return id; }
    public UUID getShareId() { return shareId; }
    public void setShareId(UUID shareId) { this.shareId = shareId; }
    public String getOwnerUserRef() { return ownerUserRef; }
    public void setOwnerUserRef(String ownerUserRef) { this.ownerUserRef = ownerUserRef; }
    public String getContactRef() { return contactRef; }
    public void setContactRef(String contactRef) { this.contactRef = contactRef; }
    public boolean isPseudonymized() { return pseudonymized; }
    public void setPseudonymized(boolean pseudonymized) { this.pseudonymized = pseudonymized; }
    public String getPseudonymKeyId() { return pseudonymKeyId; }
    public void setPseudonymKeyId(String pseudonymKeyId) { this.pseudonymKeyId = pseudonymKeyId; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public String getPrevRecordHash() { return prevRecordHash; }
    public void setPrevRecordHash(String prevRecordHash) { this.prevRecordHash = prevRecordHash; }
    public String getRecordHash() { return recordHash; }
    public void setRecordHash(String recordHash) { this.recordHash = recordHash; }
    public OffsetDateTime getRetainUntil() { return retainUntil; }
    public void setRetainUntil(OffsetDateTime retainUntil) { this.retainUntil = retainUntil; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
