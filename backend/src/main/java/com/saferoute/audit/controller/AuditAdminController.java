package com.saferoute.audit.controller;

import com.saferoute.audit.entity.AuditPseudonymKey;
import com.saferoute.audit.service.AuditPseudonymizationService;
import com.saferoute.common.dto.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.SecureRandom;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/audit")
@PreAuthorize("hasRole('ADMIN')")
public class AuditAdminController {

    private final AuditPseudonymizationService auditService;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuditAdminController(AuditPseudonymizationService auditService) {
        this.auditService = auditService;
    }

    public record RotateKeyRequest(@NotBlank String newKeyId) {}

    public record ReidentifyRequest(@NotBlank String procedureReference, @NotBlank String reason) {}

    @PostMapping("/keys/rotate")
    public ResponseEntity<ApiResponse<AuditPseudonymKey>> rotateKey(
            Authentication auth,
            @Valid @RequestBody RotateKeyRequest request,
            @RequestHeader(value = "X-Correlation-Id", required = false) String correlationId) {
        UUID actorId = (UUID) auth.getPrincipal();
        byte[] material = new byte[32];
        secureRandom.nextBytes(material);
        AuditPseudonymKey rotated = auditService.rotateKey(request.newKeyId(), material, actorId, correlationId);
        return ResponseEntity.ok(ApiResponse.ok("Audit pseudonym key rotated", rotated));
    }

    @PostMapping("/keys/{keyId}/retire")
    public ResponseEntity<ApiResponse<AuditPseudonymKey>> retireKey(
            Authentication auth,
            @PathVariable String keyId,
            @RequestHeader(value = "X-Correlation-Id", required = false) String correlationId) {
        UUID actorId = (UUID) auth.getPrincipal();
        return ResponseEntity.ok(ApiResponse.ok("Audit pseudonym key retired",
                auditService.retireKey(keyId, actorId, correlationId)));
    }

    @PostMapping("/keys/{keyId}/destroy")
    public ResponseEntity<ApiResponse<AuditPseudonymKey>> destroyKey(
            Authentication auth,
            @PathVariable String keyId,
            @RequestHeader(value = "X-Correlation-Id", required = false) String correlationId) {
        UUID actorId = (UUID) auth.getPrincipal();
        return ResponseEntity.ok(ApiResponse.ok("Audit pseudonym key destroyed",
                auditService.destroyKey(keyId, actorId, correlationId)));
    }

    @PostMapping("/records/{recordId}/reidentify")
    public ResponseEntity<ApiResponse<AuditPseudonymizationService.ReidentificationResult>> reidentify(
            Authentication auth,
            @PathVariable UUID recordId,
            @Valid @RequestBody ReidentifyRequest request,
            @RequestHeader(value = "X-Correlation-Id", required = false) String correlationId) {
        UUID actorId = (UUID) auth.getPrincipal();
        boolean isAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        return ResponseEntity.ok(ApiResponse.ok("Audit re-identification processed",
                auditService.reidentifyWithAuthorization(
                        recordId, actorId, isAdmin,
                        request.procedureReference(), request.reason(), correlationId)));
    }
}
