package com.saferoute.mobile.network;

import java.io.Serializable;
import java.util.List;

public final class ContactModels {

    private ContactModels() {
    }

    public static class EmergencyContact implements Serializable {
        public String id;
        public String fullName;
        public String relationship;
        public String phoneNumber;
        public String email;
        public String priorityTier;
        public Integer priorityOrder;
        public String verificationStatus;
        public String verifiedAt;
        public String consentStatus;
        public String consentRespondedAt;
        public String availabilityStatus;
        public boolean notifyOnSos;
        public boolean notifyOnJourney;
        public boolean notifyOnMissedCheckin;
        public String preferredChannel;
        public boolean active;
        public boolean sosEligible;
        public boolean liveLocationSharingEligible;
        public String createdAt;
        public String updatedAt;
    }

    public static class CreateContactRequest {
        public String fullName;
        public String relationship;
        public String phoneNumber;
        public String email;
        public String priorityTier;
        public Boolean notifyOnSos;
        public Boolean notifyOnJourney;
        public Boolean notifyOnMissedCheckin;
        public String preferredChannel;

        public CreateContactRequest(
                String fullName,
                String relationship,
                String phoneNumber,
                String email,
                String priorityTier,
                boolean notifyOnSos,
                boolean notifyOnJourney,
                boolean notifyOnMissedCheckin,
                String preferredChannel) {
            this.fullName = fullName;
            this.relationship = relationship;
            this.phoneNumber = phoneNumber;
            this.email = (email != null && !email.trim().isEmpty()) ? email.trim() : null;
            this.priorityTier = priorityTier;
            this.notifyOnSos = notifyOnSos;
            this.notifyOnJourney = notifyOnJourney;
            this.notifyOnMissedCheckin = notifyOnMissedCheckin;
            this.preferredChannel = preferredChannel;
        }
    }

    public static class UpdateContactRequest {
        public String fullName;
        public String relationship;
        public String phoneNumber;
        public String email;
        public String priorityTier;
        public String availabilityStatus;
        public Boolean notifyOnSos;
        public Boolean notifyOnJourney;
        public Boolean notifyOnMissedCheckin;
        public String preferredChannel;
        public Boolean active;
    }

    public static class ReorderPrioritiesRequest {
        public List<String> orderedContactIds;

        public ReorderPrioritiesRequest(List<String> orderedContactIds) {
            this.orderedContactIds = orderedContactIds;
        }
    }

    public static class ConfirmOtpRequest {
        public String otp;

        public ConfirmOtpRequest(String otp) {
            this.otp = otp;
        }
    }

    public static class RespondInvitationRequest {
        public String token;
        public String action;

        public RespondInvitationRequest(String token, String action) {
            this.token = token;
            this.action = action;
        }
    }

    public static class ContactInvitationResult {
        public String invitationId;
        public String contactId;
        public String invitationStatus;
        public String consentStatus;
        public String expiresAt;
        public boolean devMockNotificationAdapter;
        public String devInvitationToken;
    }
}
