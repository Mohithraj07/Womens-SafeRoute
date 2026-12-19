package com.saferoute.sos.dto;

import java.util.List;

public record EmergencyResourcesResponse(
        String country,
        boolean autoDispatchSupported,
        String disclaimer,
        List<IndianEmergencyResourceDto> resources
) {
}
