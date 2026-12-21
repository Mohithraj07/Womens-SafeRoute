package com.saferoute.sos.dto;

import com.saferoute.sos.entity.SosDeliveryStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record NotificationHistoryItemDto(
        UUID id,
        UUID sosEventId,
        String contactName,
        String channel,
        String destinationMasked,
        SosDeliveryStatus status,
        String providerName,
        String sanitizedErrorCode,
        int retryCount,
        OffsetDateTime confirmedAt,
        OffsetDateTime readAt,
        OffsetDateTime createdAt
) {
}
