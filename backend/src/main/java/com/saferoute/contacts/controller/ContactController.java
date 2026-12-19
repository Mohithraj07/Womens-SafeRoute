package com.saferoute.contacts.controller;

import com.saferoute.auth.dto.OtpDispatchResultDto;
import com.saferoute.common.security.ClientIpResolver;
import com.saferoute.common.dto.ApiResponse;
import com.saferoute.contacts.dto.ConfirmContactOtpRequest;
import com.saferoute.contacts.dto.ContactInvitationResultDto;
import com.saferoute.contacts.dto.CreateContactRequest;
import com.saferoute.contacts.dto.EmergencyContactDto;
import com.saferoute.contacts.dto.ReorderPrioritiesRequest;
import com.saferoute.contacts.dto.RespondInvitationRequest;
import com.saferoute.contacts.dto.UpdateContactRequest;
import com.saferoute.contacts.service.ContactInvitationService;
import com.saferoute.contacts.service.ContactVerificationService;
import com.saferoute.contacts.service.EmergencyContactService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/contacts")
@Tag(name = "Emergency Contacts", description = "Trusted emergency contact management, phone OTP verification, priority ordering, and consent invitations")
public class ContactController {

    private final EmergencyContactService contactService;
    private final ContactVerificationService verificationService;
    private final ContactInvitationService invitationService;
    private final ClientIpResolver clientIpResolver;

    public ContactController(
            EmergencyContactService contactService,
            ContactVerificationService verificationService,
            ContactInvitationService invitationService,
            ClientIpResolver clientIpResolver) {
        this.contactService = contactService;
        this.verificationService = verificationService;
        this.invitationService = invitationService;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Add an emergency contact")
    public ResponseEntity<ApiResponse<EmergencyContactDto>> createContact(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody CreateContactRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Emergency contact created", contactService.createContact(userId, request)));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "List authenticated user's emergency contacts")
    public ResponseEntity<ApiResponse<List<EmergencyContactDto>>> listContacts(
            @AuthenticationPrincipal UUID userId) {
        return ResponseEntity.ok(ApiResponse.ok("Emergency contacts fetched", contactService.listContacts(userId)));
    }

    @GetMapping("/{contactId}")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Get an emergency contact by ID")
    public ResponseEntity<ApiResponse<EmergencyContactDto>> getContact(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID contactId) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Emergency contact fetched", contactService.getContact(userId, contactId)));
    }

    @PatchMapping("/{contactId}")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Update an emergency contact")
    public ResponseEntity<ApiResponse<EmergencyContactDto>> updateContact(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID contactId,
            @Valid @RequestBody UpdateContactRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Emergency contact updated", contactService.updateContact(userId, contactId, request)));
    }

    @DeleteMapping("/{contactId}")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Delete an emergency contact")
    public ResponseEntity<ApiResponse<Void>> deleteContact(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID contactId) {
        contactService.deleteContact(userId, contactId);
        return ResponseEntity.ok(ApiResponse.ok("Emergency contact deleted", null));
    }

    @PatchMapping("/priorities")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Reorder active emergency contact priorities")
    public ResponseEntity<ApiResponse<List<EmergencyContactDto>>> reorderPriorities(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody ReorderPrioritiesRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Contact priorities updated", contactService.reorderPriorities(userId, request)));
    }

    @PostMapping("/{contactId}/verify/send")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Send phone verification OTP to an emergency contact")
    public ResponseEntity<ApiResponse<OtpDispatchResultDto>> sendVerificationOtp(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID contactId) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Verification code dispatched", verificationService.sendOtp(userId, contactId)));
    }

    @PostMapping("/{contactId}/verify/confirm")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Confirm emergency contact phone verification OTP")
    public ResponseEntity<ApiResponse<EmergencyContactDto>> confirmVerificationOtp(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID contactId,
            @Valid @RequestBody ConfirmContactOtpRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Contact phone verified", verificationService.confirmOtp(userId, contactId, request.otp())));
    }

    @PostMapping("/{contactId}/invite")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Send or resend an explicit consent invitation to an emergency contact")
    public ResponseEntity<ApiResponse<ContactInvitationResultDto>> sendInvitation(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID contactId) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Invitation dispatched", invitationService.sendInvitation(userId, contactId)));
    }

    @PostMapping("/{contactId}/consent/revoke")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Revoke continuous live-location sharing consent for a contact")
    public ResponseEntity<ApiResponse<EmergencyContactDto>> revokeConsent(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID contactId) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Contact consent revoked", invitationService.revokeConsent(userId, contactId)));
    }

    @PostMapping("/invitations/respond")
    @Operation(summary = "Accept or decline a contact consent invitation via single-use token")
    public ResponseEntity<ApiResponse<Void>> respondToInvitation(
            @Valid @RequestBody RespondInvitationRequest request,
            HttpServletRequest servletRequest) {
        invitationService.respondToInvitation(request, clientIpResolver.resolveClientIp(servletRequest));
        return ResponseEntity.ok(ApiResponse.ok("Your response has been recorded.", null));
    }
}
