package com.saferoute.sos.dto;

import com.saferoute.sos.entity.SosDeliveryStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record SosDeliveryDto(
        UUID id,
        UUID contactId,
        String contactName,
        String channel,
        String destinationMasked,
        SosDeliveryStatus status,
        int retryCount,
        OffsetDateTime nextRetryAt,
        String providerName,
        String providerMessageId,
        String sanitizedErrorCode,
        OffsetDateTime confirmedAt,
        OffsetDateTime createdAt
) {
}
