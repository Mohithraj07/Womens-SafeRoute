package com.saferoute.contacts.entity;

import com.saferoute.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "emergency_contacts")
public class EmergencyContact extends BaseEntity {

    @Column(name = "owner_user_id", nullable = false)
    private UUID ownerUserId;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(name = "relationship", nullable = false, length = 50)
    private String relationship;

    @Column(name = "phone_number", nullable = false, length = 32)
    private String phoneNumber;

    @Column(name = "normalized_phone_number", nullable = false, length = 32)
    private String normalizedPhoneNumber;

    @Column(name = "email", length = 255)
    private String email;

    @Column(name = "normalized_email", length = 255)
    private String normalizedEmail;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority_tier", nullable = false, length = 20)
    private PriorityTier priorityTier = PriorityTier.PRIMARY;

    @Column(name = "priority_order")
    private Integer priorityOrder;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false, length = 32)
    private VerificationStatus verificationStatus = VerificationStatus.UNVERIFIED;

    @Column(name = "verified_at")
    private OffsetDateTime verifiedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "consent_status", nullable = false, length = 32)
    private ConsentStatus consentStatus = ConsentStatus.PENDING;

    @Column(name = "consent_responded_at")
    private OffsetDateTime consentRespondedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "availability_status", nullable = false, length = 32)
    private AvailabilityStatus availabilityStatus = AvailabilityStatus.AVAILABLE;

    @Column(name = "notify_on_sos", nullable = false)
    private boolean notifyOnSos = true;

    @Column(name = "notify_on_journey", nullable = false)
    private boolean notifyOnJourney = false;

    @Column(name = "notify_on_missed_checkin", nullable = false)
    private boolean notifyOnMissedCheckin = true;

    @Enumerated(EnumType.STRING)
    @Column(name = "preferred_channel", nullable = false, length = 20)
    private NotificationChannel preferredChannel = NotificationChannel.SMS;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public void setOwnerUserId(UUID ownerUserId) {
        this.ownerUserId = ownerUserId;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getRelationship() {
        return relationship;
    }

    public void setRelationship(String relationship) {
        this.relationship = relationship;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public String getNormalizedPhoneNumber() {
        return normalizedPhoneNumber;
    }

    public void setNormalizedPhoneNumber(String normalizedPhoneNumber) {
        this.normalizedPhoneNumber = normalizedPhoneNumber;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getNormalizedEmail() {
        return normalizedEmail;
    }

    public void setNormalizedEmail(String normalizedEmail) {
        this.normalizedEmail = normalizedEmail;
    }

    public PriorityTier getPriorityTier() {
        return priorityTier;
    }

    public void setPriorityTier(PriorityTier priorityTier) {
        this.priorityTier = priorityTier;
    }

    public Integer getPriorityOrder() {
        return priorityOrder;
    }

    public void setPriorityOrder(Integer priorityOrder) {
        this.priorityOrder = priorityOrder;
    }

    public VerificationStatus getVerificationStatus() {
        return verificationStatus;
    }

    public void setVerificationStatus(VerificationStatus verificationStatus) {
        this.verificationStatus = verificationStatus;
    }

    public OffsetDateTime getVerifiedAt() {
        return verifiedAt;
    }

    public void setVerifiedAt(OffsetDateTime verifiedAt) {
        this.verifiedAt = verifiedAt;
    }

    public ConsentStatus getConsentStatus() {
        return consentStatus;
    }

    public void setConsentStatus(ConsentStatus consentStatus) {
        this.consentStatus = consentStatus;
    }

    public OffsetDateTime getConsentRespondedAt() {
        return consentRespondedAt;
    }

    public void setConsentRespondedAt(OffsetDateTime consentRespondedAt) {
        this.consentRespondedAt = consentRespondedAt;
    }

    public AvailabilityStatus getAvailabilityStatus() {
        return availabilityStatus;
    }

    public void setAvailabilityStatus(AvailabilityStatus availabilityStatus) {
        this.availabilityStatus = availabilityStatus;
    }

    public boolean isNotifyOnSos() {
        return notifyOnSos;
    }

    public void setNotifyOnSos(boolean notifyOnSos) {
        this.notifyOnSos = notifyOnSos;
    }

    public boolean isNotifyOnJourney() {
        return notifyOnJourney;
    }

    public void setNotifyOnJourney(boolean notifyOnJourney) {
        this.notifyOnJourney = notifyOnJourney;
    }

    public boolean isNotifyOnMissedCheckin() {
        return notifyOnMissedCheckin;
    }

    public void setNotifyOnMissedCheckin(boolean notifyOnMissedCheckin) {
        this.notifyOnMissedCheckin = notifyOnMissedCheckin;
    }

    public NotificationChannel getPreferredChannel() {
        return preferredChannel;
    }

    public void setPreferredChannel(NotificationChannel preferredChannel) {
        this.preferredChannel = preferredChannel;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public boolean isSosEligible() {
        return active && verificationStatus == VerificationStatus.VERIFIED;
    }

    public boolean isLiveLocationSharingEligible() {
        return isSosEligible() && consentStatus == ConsentStatus.ACCEPTED;
    }
}
