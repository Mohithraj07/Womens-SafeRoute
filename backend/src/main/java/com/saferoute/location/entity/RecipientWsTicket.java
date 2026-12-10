package com.saferoute.location.entity;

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
@Table(name = "recipient_ws_tickets")
public class RecipientWsTicket {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "ticket_hmac", nullable = false, unique = true, length = 128)
    private String ticketHmac;

    @Column(name = "recipient_session_id", nullable = false)
    private UUID recipientSessionId;

    @Column(name = "share_id", nullable = false)
    private UUID shareId;

    @Column(name = "journey_id", nullable = false)
    private UUID journeyId;

    @Column(name = "contact_id", nullable = false)
    private UUID contactId;

    @Column(name = "auth_version", nullable = false)
    private long authVersion;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "consumed_at")
    private OffsetDateTime consumedAt;

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC);

    public UUID getId() { return id; }
    public String getTicketHmac() { return ticketHmac; }
    public void setTicketHmac(String ticketHmac) { this.ticketHmac = ticketHmac; }
    public UUID getRecipientSessionId() { return recipientSessionId; }
    public void setRecipientSessionId(UUID recipientSessionId) { this.recipientSessionId = recipientSessionId; }
    public UUID getShareId() { return shareId; }
    public void setShareId(UUID shareId) { this.shareId = shareId; }
    public UUID getJourneyId() { return journeyId; }
    public void setJourneyId(UUID journeyId) { this.journeyId = journeyId; }
    public UUID getContactId() { return contactId; }
    public void setContactId(UUID contactId) { this.contactId = contactId; }
    public long getAuthVersion() { return authVersion; }
    public void setAuthVersion(long authVersion) { this.authVersion = authVersion; }
    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(OffsetDateTime expiresAt) { this.expiresAt = expiresAt; }
    public OffsetDateTime getConsumedAt() { return consumedAt; }
    public void setConsumedAt(OffsetDateTime consumedAt) { this.consumedAt = consumedAt; }
    public OffsetDateTime getRevokedAt() { return revokedAt; }
    public void setRevokedAt(OffsetDateTime revokedAt) { this.revokedAt = revokedAt; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
