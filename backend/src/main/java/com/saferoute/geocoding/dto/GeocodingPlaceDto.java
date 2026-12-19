package com.saferoute.geocoding.dto;

public record GeocodingPlaceDto(
        String displayName,
        String shortName,
        double latitude,
        double longitude,
        String category,
        String type,
        String countryCode,
        String attribution
) {}
