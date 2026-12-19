package com.saferoute.location.controller;

import com.saferoute.audit.service.AuditPseudonymizationService;
import com.saferoute.auth.service.RecipientPrincipal;
import com.saferoute.common.dto.ApiResponse;
import com.saferoute.common.exception.ResourceNotFoundException;
import com.saferoute.journeys.entity.Journey;
import com.saferoute.journeys.repository.JourneyRepository;
import com.saferoute.location.entity.LocationShare;
import com.saferoute.location.entity.LocationUpdate;
import com.saferoute.location.repository.LocationShareRepository;
import com.saferoute.location.repository.LocationUpdateRepository;
import com.saferoute.location.service.RecipientWsTicketService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;

@RestController
@RequestMapping("/api/v1/recipient")
public class RecipientJourneyController {

    private final JourneyRepository journeyRepository;
    private final LocationUpdateRepository locationUpdateRepository;
    private final LocationShareRepository shareRepository;
    private final AuditPseudonymizationService auditService;
    private final RecipientWsTicketService wsTicketService;

    public RecipientJourneyController(
            JourneyRepository journeyRepository,
            LocationUpdateRepository locationUpdateRepository,
            LocationShareRepository shareRepository,
            AuditPseudonymizationService auditService,
            RecipientWsTicketService wsTicketService) {
        this.journeyRepository = journeyRepository;
        this.locationUpdateRepository = locationUpdateRepository;
        this.shareRepository = shareRepository;
        this.auditService = auditService;
        this.wsTicketService = wsTicketService;
    }

    public record RecipientJourneyView(
            String journeyId,
            String status,
            String originLabel,
            String destinationLabel,
            Double latestLatitude,
            Double latestLongitude,
            Double accuracyMeters,
            OffsetDateTime lastUpdatedAt,
            boolean deviationActive
    ) {}

    @GetMapping("/journeys/current")
    public ResponseEntity<ApiResponse<RecipientJourneyView>> getSharedJourney(Authentication auth) {
        RecipientPrincipal principal = (RecipientPrincipal) auth.getPrincipal();
        Journey journey = journeyRepository.findById(principal.journeyId())
                .orElseThrow(() -> new ResourceNotFoundException("Shared journey not found"));
        LocationShare share = shareRepository.findById(principal.shareId())
                .orElseThrow(() -> new ResourceNotFoundException("Location share not found"));
        LocationUpdate latest = locationUpdateRepository.findTopByJourneyIdOrderByRecordedAtDesc(journey.getId())
                .orElse(null);

        auditService.recordEvent(share.getId(), share.getOwnerUserId(), principal.contactId(), "RECIPIENT_LOCATION_READ");

        return ResponseEntity.ok(ApiResponse.ok("Shared journey retrieved", new RecipientJourneyView(
                journey.getId().toString(),
                journey.getStatus().name(),
                journey.getOriginLabel(),
                journey.getDestinationLabel(),
                latest != null ? latest.getLatitude() : null,
                latest != null ? latest.getLongitude() : null,
                latest != null ? latest.getAccuracyMeters() : null,
                latest != null ? latest.getRecordedAt() : null,
                journey.isDeviationActive()
        )));
    }

    @PostMapping("/ws-ticket")
    public ResponseEntity<ApiResponse<RecipientWsTicketService.IssuedTicket>> issueWsTicket(Authentication auth) {
        RecipientPrincipal principal = (RecipientPrincipal) auth.getPrincipal();
        RecipientWsTicketService.IssuedTicket issued = wsTicketService.issueTicket(principal);
        return ResponseEntity.ok(ApiResponse.ok("Single-use WebSocket ticket issued", issued));
    }
}
