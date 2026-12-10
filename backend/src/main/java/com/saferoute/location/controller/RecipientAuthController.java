package com.saferoute.location.controller;

import com.saferoute.audit.service.AuditPseudonymizationService;
import com.saferoute.auth.service.JwtService;
import com.saferoute.auth.service.RateLimitService;
import com.saferoute.common.dto.ApiResponse;
import com.saferoute.common.security.ClientIpResolver;
import com.saferoute.notifications.service.OtpCryptoService;
import com.saferoute.notifications.service.RecipientOtpOutboxService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recipient-auth")
public class RecipientAuthController {

    private static final Duration RATE_LIMIT_WINDOW = Duration.ofMinutes(5);

    private final RecipientOtpOutboxService otpOutboxService;
    private final JwtService jwtService;
    private final AuditPseudonymizationService auditService;
    private final RateLimitService rateLimitService;
    private final ClientIpResolver clientIpResolver;
    private final OtpCryptoService cryptoService;

    public RecipientAuthController(
            RecipientOtpOutboxService otpOutboxService,
            JwtService jwtService,
            AuditPseudonymizationService auditService,
            RateLimitService rateLimitService,
            ClientIpResolver clientIpResolver,
            OtpCryptoService cryptoService) {
        this.otpOutboxService = otpOutboxService;
        this.jwtService = jwtService;
        this.auditService = auditService;
        this.rateLimitService = rateLimitService;
        this.clientIpResolver = clientIpResolver;
        this.cryptoService = cryptoService;
    }

    public record TokenRequest(@NotBlank String activationToken) {}

    public record ActivateRequest(
            @NotBlank String activationToken,
            @NotBlank @Pattern(regexp = "\\d{6}", message = "OTP must be 6 digits") String otp
    ) {}

    public record RecipientAuthResponse(
            String recipientAccessToken,
            UUID recipientSessionId,
            UUID shareId,
            UUID journeyId,
            OffsetDateTime expiresAt
    ) {}

    @PostMapping("/challenge")
    public ResponseEntity<ApiResponse<RecipientOtpOutboxService.ChallengeResult>> requestChallenge(
            HttpServletRequest httpRequest,
            @Valid @RequestBody TokenRequest request) {
        enforceRateLimits(httpRequest, "challenge", request.activationToken(), 20, 10);
        RecipientOtpOutboxService.ChallengeResult result =
                otpOutboxService.issueOrResendChallenge(request.activationToken(), false);
        return ResponseEntity.ok(ApiResponse.ok("Verification OTP dispatched to verified contact number", result));
    }

    @PostMapping("/resend")
    public ResponseEntity<ApiResponse<RecipientOtpOutboxService.ChallengeResult>> resendChallenge(
            HttpServletRequest httpRequest,
            @Valid @RequestBody TokenRequest request) {
        enforceRateLimits(httpRequest, "resend", request.activationToken(), 15, 6);
        RecipientOtpOutboxService.ChallengeResult result =
                otpOutboxService.issueOrResendChallenge(request.activationToken(), true);
        return ResponseEntity.ok(ApiResponse.ok("Verification OTP resent", result));
    }

    @PostMapping("/activate")
    public ResponseEntity<ApiResponse<RecipientAuthResponse>> activate(
            HttpServletRequest httpRequest,
            @Valid @RequestBody ActivateRequest request) {
        enforceRateLimits(httpRequest, "activate", request.activationToken(), 25, 10);
        RecipientOtpOutboxService.ActivationResult activation =
                otpOutboxService.verifyOtpAndActivate(request.activationToken(), request.otp());

        String jwt = jwtService.generateRecipientAccessToken(
                activation.contact().getId(),
                activation.session().getId(),
                activation.share().getId(),
                activation.share().getJourneyId(),
                activation.share().getAuthVersion(),
                activation.session().getExpiresAt().toInstant()
        );

        auditService.recordEvent(
                activation.share().getId(),
                activation.share().getOwnerUserId(),
                activation.contact().getId(),
                "RECIPIENT_SESSION_ACTIVATED");

        return ResponseEntity.ok(ApiResponse.ok("Recipient session activated", new RecipientAuthResponse(
                jwt,
                activation.session().getId(),
                activation.share().getId(),
                activation.share().getJourneyId(),
                activation.session().getExpiresAt()
        )));
    }

    private void enforceRateLimits(
            HttpServletRequest httpRequest,
            String endpoint,
            String rawActivationToken,
            int ipMax,
            int tokenMax) {
        String ip = clientIpResolver.resolveClientIp(httpRequest);
        String ipHash = cryptoService.hmacSha256("ip:" + ip).substring(0, 24);
        String tokenScopeHash = cryptoService.hmacSha256("token:" + rawActivationToken).substring(0, 24);

        rateLimitService.checkAndIncrementStrict("recipient-auth:" + endpoint + ":ip:" + ipHash, ipMax, RATE_LIMIT_WINDOW);
        rateLimitService.checkAndIncrementStrict("recipient-auth:" + endpoint + ":tok:" + tokenScopeHash, tokenMax, RATE_LIMIT_WINDOW);
    }
}
