package com.saferoute.contacts.dto;

import com.saferoute.contacts.entity.AvailabilityStatus;
import com.saferoute.contacts.entity.ConsentStatus;
import com.saferoute.contacts.entity.NotificationChannel;
import com.saferoute.contacts.entity.PriorityTier;
import com.saferoute.contacts.entity.VerificationStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record EmergencyContactDto(
        UUID id,
        String fullName,
        String relationship,
        String phoneNumber,
        String email,
        PriorityTier priorityTier,
        Integer priorityOrder,
        VerificationStatus verificationStatus,
        OffsetDateTime verifiedAt,
        ConsentStatus consentStatus,
        OffsetDateTime consentRespondedAt,
        AvailabilityStatus availabilityStatus,
        boolean notifyOnSos,
        boolean notifyOnJourney,
        boolean notifyOnMissedCheckin,
        NotificationChannel preferredChannel,
        boolean active,
        boolean sosEligible,
        boolean liveLocationSharingEligible,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
