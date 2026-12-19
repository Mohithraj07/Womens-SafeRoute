package com.saferoute.contacts.dto;

import com.saferoute.contacts.entity.ConsentStatus;
import com.saferoute.contacts.entity.InvitationStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ContactInvitationResultDto(
        UUID invitationId,
        UUID contactId,
        InvitationStatus invitationStatus,
        ConsentStatus consentStatus,
        OffsetDateTime expiresAt,
        boolean devMockNotificationAdapter,
        String devInvitationToken
) {
}
