package com.saferoute.sos.dto;

public record IndianEmergencyResourceDto(
        String number,
        String name,
        String description,
        boolean available24x7
) {
}
