package com.saferoute.notifications.entity;

import com.saferoute.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "notification_outbox")
public class NotificationOutbox extends BaseEntity {

    public enum DispatchStatus {
        PENDING,
        DISPATCHING,
        DISPATCH_COMMITTED,
        DISPATCHED_PROVIDER_ACCEPTED,
        DISPATCH_STATUS_UNKNOWN,
        CANCELLED_SUPERSEDED,
        FAILED_EXHAUSTED,
        FAILED_CRYPTO
    }

    @Column(name = "activation_token_id", nullable = false)
    private UUID activationTokenId;

    @Column(name = "challenge_id", nullable = false, unique = true)
    private UUID challengeId;

    @Column(name = "dispatch_idempotency_key", nullable = false, unique = true)
    private UUID dispatchIdempotencyKey;

    @Column(name = "otp_ciphertext", columnDefinition = "TEXT")
    private String otpCiphertext;

    @Column(name = "enc_key_id", length = 64)
    private String encKeyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "dispatch_status", nullable = false, length = 40)
    private DispatchStatus dispatchStatus = DispatchStatus.PENDING;

    @Column(name = "retry_count", nullable = false)
    private int retryCount;

    @Column(name = "next_retry_at")
    private OffsetDateTime nextRetryAt;

    @Column(name = "locked_at")
    private OffsetDateTime lockedAt;

    @Column(name = "provider_name", length = 64)
    private String providerName;

    @Column(name = "provider_message_id", length = 128)
    private String providerMessageId;

    @Column(name = "provider_http_status")
    private Integer providerHttpStatus;

    @Column(name = "provider_response_code", length = 64)
    private String providerResponseCode;

    @Column(name = "provider_accepted_at")
    private OffsetDateTime providerAcceptedAt;

    public UUID getActivationTokenId() { return activationTokenId; }
    public void setActivationTokenId(UUID activationTokenId) { this.activationTokenId = activationTokenId; }
    public UUID getChallengeId() { return challengeId; }
    public void setChallengeId(UUID challengeId) { this.challengeId = challengeId; }
    public UUID getDispatchIdempotencyKey() { return dispatchIdempotencyKey; }
    public void setDispatchIdempotencyKey(UUID dispatchIdempotencyKey) { this.dispatchIdempotencyKey = dispatchIdempotencyKey; }
    public String getOtpCiphertext() { return otpCiphertext; }
    public void setOtpCiphertext(String otpCiphertext) { this.otpCiphertext = otpCiphertext; }
    public String getEncKeyId() { return encKeyId; }
    public void setEncKeyId(String encKeyId) { this.encKeyId = encKeyId; }
    public DispatchStatus getDispatchStatus() { return dispatchStatus; }
    public void setDispatchStatus(DispatchStatus dispatchStatus) { this.dispatchStatus = dispatchStatus; }
    public int getRetryCount() { return retryCount; }
    public void setRetryCount(int retryCount) { this.retryCount = retryCount; }
    public OffsetDateTime getNextRetryAt() { return nextRetryAt; }
    public void setNextRetryAt(OffsetDateTime nextRetryAt) { this.nextRetryAt = nextRetryAt; }
    public OffsetDateTime getLockedAt() { return lockedAt; }
    public void setLockedAt(OffsetDateTime lockedAt) { this.lockedAt = lockedAt; }
    public String getProviderName() { return providerName; }
    public void setProviderName(String providerName) { this.providerName = providerName; }
    public String getProviderMessageId() { return providerMessageId; }
    public void setProviderMessageId(String providerMessageId) { this.providerMessageId = providerMessageId; }
    public Integer getProviderHttpStatus() { return providerHttpStatus; }
    public void setProviderHttpStatus(Integer providerHttpStatus) { this.providerHttpStatus = providerHttpStatus; }
    public String getProviderResponseCode() { return providerResponseCode; }
    public void setProviderResponseCode(String providerResponseCode) { this.providerResponseCode = providerResponseCode; }
    public OffsetDateTime getProviderAcceptedAt() { return providerAcceptedAt; }
    public void setProviderAcceptedAt(OffsetDateTime providerAcceptedAt) { this.providerAcceptedAt = providerAcceptedAt; }
}
