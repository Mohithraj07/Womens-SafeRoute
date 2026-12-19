package com.saferoute.contacts.dto;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;
import java.util.UUID;

public record ReorderPrioritiesRequest(
        @NotEmpty(message = "Ordered contact IDs are required")
        List<UUID> orderedContactIds
) {
}
