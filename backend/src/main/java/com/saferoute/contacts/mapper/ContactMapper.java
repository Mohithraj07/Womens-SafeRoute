package com.saferoute.contacts.mapper;

import com.saferoute.contacts.dto.EmergencyContactDto;
import com.saferoute.contacts.entity.ConsentStatus;
import com.saferoute.contacts.entity.EmergencyContact;
import com.saferoute.contacts.entity.VerificationStatus;
import org.springframework.stereotype.Component;

@Component
public class ContactMapper {

    public EmergencyContactDto toDto(EmergencyContact contact) {
        boolean verified = contact.getVerificationStatus() == VerificationStatus.VERIFIED;
        boolean sosEligible = contact.isActive() && verified;
        boolean liveLocationEligible = sosEligible && contact.getConsentStatus() == ConsentStatus.ACCEPTED;

        return new EmergencyContactDto(
                contact.getId(),
                contact.getFullName(),
                contact.getRelationship(),
                contact.getNormalizedPhoneNumber(),
                contact.getEmail(),
                contact.getPriorityTier(),
                contact.getPriorityOrder(),
                contact.getVerificationStatus(),
                contact.getVerifiedAt(),
                contact.getConsentStatus(),
                contact.getConsentRespondedAt(),
                contact.getAvailabilityStatus(),
                contact.isNotifyOnSos(),
                contact.isNotifyOnJourney(),
                contact.isNotifyOnMissedCheckin(),
                contact.getPreferredChannel(),
                contact.isActive(),
                sosEligible,
                liveLocationEligible,
                contact.getCreatedAt(),
                contact.getUpdatedAt()
        );
    }
}
