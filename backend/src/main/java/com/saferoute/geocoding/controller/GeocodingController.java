package com.saferoute.geocoding.controller;

import com.saferoute.auth.service.RateLimitService;
import com.saferoute.common.dto.ApiResponse;
import com.saferoute.geocoding.dto.GeocodingPlaceDto;
import com.saferoute.geocoding.service.NominatimGeocodingService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.List;

@RestController
@RequestMapping("/api/v1/geocoding")
public class GeocodingController {

    private final NominatimGeocodingService geocodingService;
    private final RateLimitService rateLimitService;

    public GeocodingController(
            NominatimGeocodingService geocodingService,
            RateLimitService rateLimitService) {
        this.geocodingService = geocodingService;
        this.rateLimitService = rateLimitService;
    }

    @GetMapping("/search")
    public ResponseEntity<ApiResponse<List<GeocodingPlaceDto>>> search(
            @RequestParam("q") String query,
            @RequestParam(value = "limit", defaultValue = "5") int limit,
            Authentication authentication) {
        rateLimitService.checkAndIncrement("geocode:" + authentication.getName(), 30, Duration.ofMinutes(1));
        List<GeocodingPlaceDto> results = geocodingService.search(query, limit);
        return ResponseEntity.ok(ApiResponse.ok("Places resolved", results));
    }

    @GetMapping("/reverse")
    public ResponseEntity<ApiResponse<GeocodingPlaceDto>> reverse(
            @RequestParam("lat") double lat,
            @RequestParam("lng") double lng,
            Authentication authentication) {
        rateLimitService.checkAndIncrement("geocode:" + authentication.getName(), 30, Duration.ofMinutes(1));
        GeocodingPlaceDto place = geocodingService.reverse(lat, lng);
        return ResponseEntity.ok(ApiResponse.ok("Location resolved", place));
    }
}
