package com.saferoute.journeys.controller;

import com.saferoute.common.dto.ApiResponse;
import com.saferoute.incidents.entity.IncidentEvidenceHold;
import com.saferoute.journeys.entity.Journey;
import com.saferoute.journeys.entity.JourneyStatus;
import com.saferoute.journeys.service.JourneyService;
import com.saferoute.location.entity.LocationShare;
import com.saferoute.location.service.RevocationBarrierService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/journeys")
public class JourneyController {

    private final JourneyService journeyService;

    public JourneyController(JourneyService journeyService) {
        this.journeyService = journeyService;
    }

    public record PlanJourneyRequest(
            @DecimalMin("-90.0") @DecimalMax("90.0") double originLat,
            @DecimalMin("-180.0") @DecimalMax("180.0") double originLng,
            String originLabel,
            @DecimalMin("-90.0") @DecimalMax("90.0") double destinationLat,
            @DecimalMin("-180.0") @DecimalMax("180.0") double destinationLng,
            String destinationLabel,
            String profile
    ) {}

    public record StartJourneyRequest(UUID routeId) {}

    public record IngestLocationRequest(
            @DecimalMin("-90.0") @DecimalMax("90.0") double latitude,
            @DecimalMin("-180.0") @DecimalMax("180.0") double longitude,
            @Positive double accuracyMeters,
            Double speedMps,
            OffsetDateTime recordedAt
    ) {}

    public record IncidentHoldRequest(
            @NotBlank String holdType,
            @NotBlank String reason,
            Integer retainDays
    ) {}

    public record CreateShareRequest(
            @NotNull UUID contactId,
            Integer durationHours
    ) {}

    @PostMapping
    public ResponseEntity<ApiResponse<JourneyService.JourneyDetail>> planJourney(
            Authentication auth,
            @Valid @RequestBody PlanJourneyRequest request) {
        UUID userId = (UUID) auth.getPrincipal();
        JourneyService.JourneyDetail detail = journeyService.planJourney(
                userId,
                request.originLat(), request.originLng(), request.originLabel(),
                request.destinationLat(), request.destinationLng(), request.destinationLabel(),
                request.profile());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Journey planned", detail));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<Journey>>> listJourneys(Authentication auth) {
        UUID userId = (UUID) auth.getPrincipal();
        return ResponseEntity.ok(ApiResponse.ok("Journeys retrieved", journeyService.listJourneys(userId)));
    }

    @GetMapping("/{journeyId}")
    public ResponseEntity<ApiResponse<JourneyService.JourneyDetail>> getJourney(
            Authentication auth,
            @PathVariable UUID journeyId) {
        UUID userId = (UUID) auth.getPrincipal();
        return ResponseEntity.ok(ApiResponse.ok("Journey retrieved", journeyService.getJourneyDetail(userId, journeyId)));
    }

    @PostMapping("/{journeyId}/start")
    public ResponseEntity<ApiResponse<Journey>> startJourney(
            Authentication auth,
            @PathVariable UUID journeyId,
            @RequestBody(required = false) StartJourneyRequest request) {
        UUID userId = (UUID) auth.getPrincipal();
        UUID routeId = request != null ? request.routeId() : null;
        return ResponseEntity.ok(ApiResponse.ok("Journey started", journeyService.startJourney(userId, journeyId, routeId)));
    }

    @PostMapping("/{journeyId}/complete")
    public ResponseEntity<ApiResponse<Journey>> completeJourney(
            Authentication auth,
            @PathVariable UUID journeyId) {
        UUID userId = (UUID) auth.getPrincipal();
        return ResponseEntity.ok(ApiResponse.ok("Journey completed",
                journeyService.endJourney(userId, journeyId, JourneyStatus.COMPLETED)));
    }

    @PostMapping("/{journeyId}/cancel")
    public ResponseEntity<ApiResponse<Journey>> cancelJourney(
            Authentication auth,
            @PathVariable UUID journeyId) {
        UUID userId = (UUID) auth.getPrincipal();
        return ResponseEntity.ok(ApiResponse.ok("Journey cancelled",
                journeyService.endJourney(userId, journeyId, JourneyStatus.CANCELLED)));
    }

    @PostMapping("/{journeyId}/locations")
    public ResponseEntity<ApiResponse<JourneyService.LocationIngestResult>> ingestLocation(
            Authentication auth,
            @PathVariable UUID journeyId,
            @Valid @RequestBody IngestLocationRequest request) {
        UUID userId = (UUID) auth.getPrincipal();
        JourneyService.LocationIngestResult result = journeyService.ingestLocation(
                userId, journeyId,
                request.latitude(), request.longitude(),
                request.accuracyMeters(), request.speedMps(), request.recordedAt());
        return ResponseEntity.ok(ApiResponse.ok("Location updated", result));
    }

    @PostMapping("/{journeyId}/incident-hold")
    public ResponseEntity<ApiResponse<IncidentEvidenceHold>> placeIncidentHold(
            Authentication auth,
            @PathVariable UUID journeyId,
            @Valid @RequestBody IncidentHoldRequest request) {
        UUID userId = (UUID) auth.getPrincipal();
        int days = request.retainDays() != null ? request.retainDays() : 90;
        IncidentEvidenceHold hold = journeyService.placeIncidentHold(
                userId, journeyId, request.holdType(), request.reason(), days);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Incident evidence hold placed", hold));
    }

    @PostMapping("/{journeyId}/shares")
    public ResponseEntity<ApiResponse<JourneyService.ShareCreationResult>> createShare(
            Authentication auth,
            @PathVariable UUID journeyId,
            @Valid @RequestBody CreateShareRequest request) {
        UUID userId = (UUID) auth.getPrincipal();
        JourneyService.ShareCreationResult result = journeyService.createLocationShare(
                userId, journeyId, request.contactId(), request.durationHours());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Location share created", result));
    }

    @PostMapping("/{journeyId}/shares/{shareId}/revoke")
    public ResponseEntity<ApiResponse<RevocationBarrierService.RevocationResult>> revokeShare(
            Authentication auth,
            @PathVariable UUID journeyId,
            @PathVariable UUID shareId) {
        UUID userId = (UUID) auth.getPrincipal();
        RevocationBarrierService.RevocationResult result = journeyService.revokeLocationShare(userId, journeyId, shareId);
        HttpStatus status = result.barrierSatisfied() ? HttpStatus.OK : HttpStatus.ACCEPTED;
        String msg = result.barrierSatisfied()
                ? "Location share revoked and all barriers verified"
                : "Location share revocation committed; barrier verification pending";
        return ResponseEntity.status(status).body(ApiResponse.ok(msg, result));
    }
}
