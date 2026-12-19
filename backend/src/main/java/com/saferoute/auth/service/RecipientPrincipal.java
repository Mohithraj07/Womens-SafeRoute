package com.saferoute.auth.service;

import java.util.UUID;

public record RecipientPrincipal(
        UUID contactId,
        UUID recipientSessionId,
        UUID shareId,
        UUID journeyId,
        long authVersion
) {
}
