package com.saferoute.sos.dto;

import com.saferoute.sos.entity.SosStatus;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record SosEventDto(
        UUID id,
        UUID userId,
        UUID journeyId,
        SosStatus status,
        String triggerSource,
        Double latitude,
        Double longitude,
        Double accuracyMeters,
        String note,
        String cancelReason,
        UUID evidenceHoldId,
        OffsetDateTime activatedAt,
        OffsetDateTime cancelledAt,
        OffsetDateTime resolvedAt,
        List<SosDeliveryDto> deliveries
) {
}
