package com.saferoute.safety.controller;

import com.saferoute.auth.service.RateLimitService;
import com.saferoute.common.dto.ApiResponse;
import com.saferoute.safety.dto.CreateObservationRequest;
import com.saferoute.safety.dto.OverpassIngestRequest;
import com.saferoute.safety.dto.PbfCoverageDto;
import com.saferoute.safety.dto.PbfIngestRequest;
import com.saferoute.safety.dto.ReviewObservationRequest;
import com.saferoute.safety.dto.SafetyImportRunDto;
import com.saferoute.safety.dto.SafetyObservationDto;
import com.saferoute.safety.service.LocalOsmPbfSafetyImporter;
import com.saferoute.safety.service.SafetyObservationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/safety/observations")
public class SafetyObservationController {

    private final SafetyObservationService observationService;
    private final LocalOsmPbfSafetyImporter pbfImporter;
    private final RateLimitService rateLimitService;

    public SafetyObservationController(
            SafetyObservationService observationService,
            LocalOsmPbfSafetyImporter pbfImporter,
            RateLimitService rateLimitService) {
        this.observationService = observationService;
        this.pbfImporter = pbfImporter;
        this.rateLimitService = rateLimitService;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<SafetyObservationDto>> submitObservation(
            Authentication auth,
            @Valid @RequestBody CreateObservationRequest request) {
        UUID userId = (UUID) auth.getPrincipal();
        SafetyObservationDto created = observationService.submitObservation(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Safety observation submitted for review", created));
    }

    @GetMapping("/mine")
    public ResponseEntity<ApiResponse<List<SafetyObservationDto>>> getMyObservations(Authentication auth) {
        UUID userId = (UUID) auth.getPrincipal();
        return ResponseEntity.ok(ApiResponse.ok(
                "User safety observations retrieved",
                observationService.getMyObservations(userId)));
    }

    @GetMapping("/area")
    public ResponseEntity<ApiResponse<List<SafetyObservationDto>>> getAreaObservations(
            @RequestParam double lat,
            @RequestParam double lng) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Area safety observations retrieved",
                observationService.getApprovedAreaObservations(lat, lng)));
    }

    @GetMapping("/pending")
    @PreAuthorize("hasRole('ADMIN') or hasRole('MODERATOR')")
    public ResponseEntity<ApiResponse<List<SafetyObservationDto>>> getPendingObservations() {
        return ResponseEntity.ok(ApiResponse.ok(
                "Pending safety observations retrieved",
                observationService.getPendingObservations()));
    }

    @PostMapping("/{id}/review")
    @PreAuthorize("hasRole('ADMIN') or hasRole('MODERATOR')")
    public ResponseEntity<ApiResponse<SafetyObservationDto>> reviewObservation(
            Authentication auth,
            @PathVariable UUID id,
            @Valid @RequestBody ReviewObservationRequest request) {
        UUID adminUserId = (UUID) auth.getPrincipal();
        return ResponseEntity.ok(ApiResponse.ok(
                "Safety observation reviewed",
                observationService.reviewObservation(adminUserId, id, request)));
    }

    @PostMapping("/ingest/osm")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<List<SafetyObservationDto>>> ingestFromOsm(
            Authentication auth,
            @Valid @RequestBody OverpassIngestRequest request) {
        UUID adminUserId = (UUID) auth.getPrincipal();
        rateLimitService.checkAndIncrement("osm-ingest:" + adminUserId, 10, Duration.ofMinutes(1));
        List<SafetyObservationDto> ingested = observationService.ingestFromOsmOverpass(
                adminUserId,
                request.south(),
                request.west(),
                request.north(),
                request.east());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("OSM Overpass observations ingested for review", ingested));
    }

    @GetMapping("/ingest/pbf/coverage")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<PbfCoverageDto>> getPbfCoverage() {
        return ResponseEntity.ok(ApiResponse.ok("Local OSM PBF dataset coverage", pbfImporter.getCoverage()));
    }

    @GetMapping("/ingest/pbf/runs")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<List<SafetyImportRunDto>>> listPbfImportRuns() {
        return ResponseEntity.ok(ApiResponse.ok("Local OSM PBF import runs", pbfImporter.listImportRuns()));
    }

    @PostMapping("/ingest/pbf")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<SafetyImportRunDto>> ingestFromLocalPbf(
            Authentication auth,
            @RequestBody(required = false) PbfIngestRequest request) {
        UUID adminUserId = (UUID) auth.getPrincipal();
        rateLimitService.checkAndIncrement("pbf-ingest:" + adminUserId, 5, Duration.ofMinutes(1));
        SafetyImportRunDto run = pbfImporter.startAsyncImport(adminUserId, request);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.ok("Local OSM PBF import started", run));
    }
}
