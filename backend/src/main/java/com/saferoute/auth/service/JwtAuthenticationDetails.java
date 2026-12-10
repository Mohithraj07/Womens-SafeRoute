package com.saferoute.auth.service;

import java.util.UUID;

public record JwtAuthenticationDetails(
        UUID sessionId,
        Object webDetails
) {
}
