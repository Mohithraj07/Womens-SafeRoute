package com.saferoute.common.dto;

import java.time.OffsetDateTime;

public record HealthStatusDto(
        String status,
        String service,
        String version,
        String environment,
        OffsetDateTime timestamp
) {
}
