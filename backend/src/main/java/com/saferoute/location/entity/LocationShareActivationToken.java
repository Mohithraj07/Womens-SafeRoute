package com.saferoute.location.entity;

import com.saferoute.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "location_share_activation_tokens")
public class LocationShareActivationToken extends BaseEntity {

    @Column(name = "share_id", nullable = false)
    private UUID shareId;

    @Column(name = "token_hmac", nullable = false, unique = true, length = 128)
    private String tokenHmac;

    @Column(name = "active_challenge_id")
    private UUID activeChallengeId;

    @Column(name = "otp_hmac", length = 128)
    private String otpHmac;

    @Column(name = "hmac_key_id", length = 64)
    private String hmacKeyId;

    @Column(name = "otp_expires_at")
    private OffsetDateTime otpExpiresAt;

    @Column(name = "otp_attempts", nullable = false)
    private int otpAttempts;

    @Column(name = "otp_resend_count", nullable = false)
    private int otpResendCount;

    @Column(name = "last_otp_sent_at")
    private OffsetDateTime lastOtpSentAt;

    @Column(name = "consumed_at")
    private OffsetDateTime consumedAt;

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    public UUID getShareId() { return shareId; }
    public void setShareId(UUID shareId) { this.shareId = shareId; }
    public String getTokenHmac() { return tokenHmac; }
    public void setTokenHmac(String tokenHmac) { this.tokenHmac = tokenHmac; }
    public UUID getActiveChallengeId() { return activeChallengeId; }
    public void setActiveChallengeId(UUID activeChallengeId) { this.activeChallengeId = activeChallengeId; }
    public String getOtpHmac() { return otpHmac; }
    public void setOtpHmac(String otpHmac) { this.otpHmac = otpHmac; }
    public String getHmacKeyId() { return hmacKeyId; }
    public void setHmacKeyId(String hmacKeyId) { this.hmacKeyId = hmacKeyId; }
    public OffsetDateTime getOtpExpiresAt() { return otpExpiresAt; }
    public void setOtpExpiresAt(OffsetDateTime otpExpiresAt) { this.otpExpiresAt = otpExpiresAt; }
    public int getOtpAttempts() { return otpAttempts; }
    public void setOtpAttempts(int otpAttempts) { this.otpAttempts = otpAttempts; }
    public int getOtpResendCount() { return otpResendCount; }
    public void setOtpResendCount(int otpResendCount) { this.otpResendCount = otpResendCount; }
    public OffsetDateTime getLastOtpSentAt() { return lastOtpSentAt; }
    public void setLastOtpSentAt(OffsetDateTime lastOtpSentAt) { this.lastOtpSentAt = lastOtpSentAt; }
    public OffsetDateTime getConsumedAt() { return consumedAt; }
    public void setConsumedAt(OffsetDateTime consumedAt) { this.consumedAt = consumedAt; }
    public OffsetDateTime getRevokedAt() { return revokedAt; }
    public void setRevokedAt(OffsetDateTime revokedAt) { this.revokedAt = revokedAt; }
    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(OffsetDateTime expiresAt) { this.expiresAt = expiresAt; }
}
