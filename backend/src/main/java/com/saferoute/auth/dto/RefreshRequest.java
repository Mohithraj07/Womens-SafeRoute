package com.saferoute.auth.dto;

import com.saferoute.auth.entity.ClientType;

public record RefreshRequest(
        String refreshToken,
        ClientType clientType
) {
}
