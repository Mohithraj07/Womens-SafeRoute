package com.saferoute.location.entity;

import com.saferoute.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "recipient_access_sessions")
public class RecipientAccessSession extends BaseEntity {

    @Column(name = "activation_token_id", nullable = false, unique = true)
    private UUID activationTokenId;

    @Column(name = "share_id", nullable = false)
    private UUID shareId;

    @Column(name = "contact_id", nullable = false)
    private UUID contactId;

    @Enumerated(EnumType.STRING)
    @Column(name = "revocation_state", nullable = false, length = 24)
    private LocationShare.RevocationState revocationState = LocationShare.RevocationState.ACTIVE;

    @Column(name = "auth_version", nullable = false)
    private long authVersion = 1L;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    public UUID getActivationTokenId() { return activationTokenId; }
    public void setActivationTokenId(UUID activationTokenId) { this.activationTokenId = activationTokenId; }
    public UUID getShareId() { return shareId; }
    public void setShareId(UUID shareId) { this.shareId = shareId; }
    public UUID getContactId() { return contactId; }
    public void setContactId(UUID contactId) { this.contactId = contactId; }
    public LocationShare.RevocationState getRevocationState() { return revocationState; }
    public void setRevocationState(LocationShare.RevocationState revocationState) { this.revocationState = revocationState; }
    public long getAuthVersion() { return authVersion; }
    public void setAuthVersion(long authVersion) { this.authVersion = authVersion; }
    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(OffsetDateTime expiresAt) { this.expiresAt = expiresAt; }
    public OffsetDateTime getRevokedAt() { return revokedAt; }
    public void setRevokedAt(OffsetDateTime revokedAt) { this.revokedAt = revokedAt; }
}
