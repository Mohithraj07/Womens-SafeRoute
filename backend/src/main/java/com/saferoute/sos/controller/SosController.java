package com.saferoute.sos.controller;

import com.saferoute.common.dto.ApiResponse;
import com.saferoute.sos.dto.ActivateSosRequest;
import com.saferoute.sos.dto.CancelSosRequest;
import com.saferoute.sos.dto.EmergencyResourcesResponse;
import com.saferoute.sos.dto.NotificationHistoryItemDto;
import com.saferoute.sos.dto.RegisterPushTokenRequest;
import com.saferoute.sos.dto.SosEventDto;
import com.saferoute.sos.dto.UserPushTokenDto;
import com.saferoute.sos.service.SosService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@Tag(name = "SOS & Emergency Notifications", description = "SOS activation, cancellation, resolution, delivery retries, push tokens, and Indian emergency helplines")
public class SosController {

    private final SosService sosService;

    public SosController(SosService sosService) {
        this.sosService = sosService;
    }

    @PostMapping("/api/v1/sos/activate")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Activate an emergency SOS alert and notify emergency contacts")
    public ResponseEntity<ApiResponse<SosEventDto>> activateSos(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody(required = false) ActivateSosRequest request) {
        ActivateSosRequest effective = request != null
                ? request
                : new ActivateSosRequest(null, null, null, null, null, null);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("SOS activated", sosService.activateSos(userId, effective)));
    }

    @PostMapping("/api/v1/sos/{sosId}/cancel")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Cancel an active SOS alert")
    public ResponseEntity<ApiResponse<SosEventDto>> cancelSos(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID sosId,
            @Valid @RequestBody(required = false) CancelSosRequest request) {
        String reason = request != null ? request.reason() : null;
        return ResponseEntity.ok(ApiResponse.ok("SOS cancelled", sosService.cancelSos(userId, sosId, reason)));
    }

    @PostMapping("/api/v1/sos/{sosId}/resolve")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Resolve an active SOS alert")
    public ResponseEntity<ApiResponse<SosEventDto>> resolveSos(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID sosId) {
        return ResponseEntity.ok(ApiResponse.ok("SOS resolved", sosService.resolveSos(userId, sosId)));
    }

    @PostMapping("/api/v1/sos/{sosId}/retry")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Retry failed or unknown-status SOS notification deliveries")
    public ResponseEntity<ApiResponse<SosEventDto>> retryFailedDeliveries(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID sosId) {
        return ResponseEntity.ok(ApiResponse.ok("SOS deliveries retried", sosService.retryFailedDeliveries(userId, sosId)));
    }

    @GetMapping("/api/v1/sos")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Get SOS history for authenticated user")
    public ResponseEntity<ApiResponse<List<SosEventDto>>> getSosHistory(
            @AuthenticationPrincipal UUID userId) {
        return ResponseEntity.ok(ApiResponse.ok("SOS history fetched", sosService.getSosHistory(userId)));
    }

    @GetMapping("/api/v1/sos/{sosId}")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Get SOS event details by ID")
    public ResponseEntity<ApiResponse<SosEventDto>> getSosDetail(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID sosId) {
        return ResponseEntity.ok(ApiResponse.ok("SOS detail fetched", sosService.getSosDetail(userId, sosId)));
    }

    @GetMapping("/api/v1/sos/emergency-resources")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Get Indian emergency helpline numbers and dispatch disclaimer")
    public ResponseEntity<ApiResponse<EmergencyResourcesResponse>> getIndianEmergencyResources() {
        return ResponseEntity.ok(ApiResponse.ok(
                "Indian emergency resources fetched", sosService.getIndianEmergencyResources()));
    }

    @GetMapping("/api/v1/notifications/history")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Get SOS notification delivery history for authenticated user")
    public ResponseEntity<ApiResponse<List<NotificationHistoryItemDto>>> getNotificationHistory(
            @AuthenticationPrincipal UUID userId) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Notification history fetched", sosService.getNotificationHistory(userId)));
    }

    @GetMapping("/api/v1/notifications/unread-count")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Get unread notification count for authenticated user")
    public ResponseEntity<ApiResponse<Long>> getUnreadNotificationCount(
            @AuthenticationPrincipal UUID userId) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Unread notification count fetched", sosService.getUnreadNotificationCount(userId)));
    }

    @PostMapping("/api/v1/notifications/{notificationId}/read")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Mark a notification as read for authenticated user")
    public ResponseEntity<ApiResponse<NotificationHistoryItemDto>> markNotificationAsRead(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID notificationId) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Notification marked as read", sosService.markNotificationAsRead(userId, notificationId)));
    }

    @PostMapping("/api/v1/notifications/read-all")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Mark all notifications as read for authenticated user")
    public ResponseEntity<ApiResponse<Integer>> markAllNotificationsAsRead(
            @AuthenticationPrincipal UUID userId) {
        return ResponseEntity.ok(ApiResponse.ok(
                "All notifications marked as read", sosService.markAllNotificationsAsRead(userId)));
    }

    @PostMapping("/api/v1/notifications/push-token")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Register or refresh a device push notification token")
    public ResponseEntity<ApiResponse<UserPushTokenDto>> registerPushToken(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody RegisterPushTokenRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Push token registered",
                        sosService.registerPushToken(userId, request.platform(), request.token())));
    }
}
