package com.saferoute.auth.service;

import com.saferoute.auth.dto.OtpDispatchResultDto;
import com.saferoute.auth.entity.OtpPurpose;
import com.saferoute.auth.entity.OtpVerification;
import com.saferoute.auth.exception.AuthException;
import com.saferoute.auth.repository.OtpVerificationRepository;
import com.saferoute.users.entity.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Service
public class OtpService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final OtpVerificationRepository otpRepository;
    private final TokenHashService tokenHashService;
    private final OtpProvider otpProvider;
    private final RateLimitService rateLimitService;
    private final long expirySeconds;
    private final int maxAttempts;
    private final long resendCooldownSeconds;
    private final boolean devExposeInResponse;
    private final String environment;

    public OtpService(
            OtpVerificationRepository otpRepository,
            TokenHashService tokenHashService,
            OtpProvider otpProvider,
            RateLimitService rateLimitService,
            @Value("${saferoute.otp.expiry-seconds:300}") long expirySeconds,
            @Value("${saferoute.otp.max-attempts:5}") int maxAttempts,
            @Value("${saferoute.otp.resend-cooldown-seconds:60}") long resendCooldownSeconds,
            @Value("${saferoute.otp.dev-expose-in-response:false}") boolean devExposeInResponse,
            @Value("${saferoute.environment:development}") String environment) {
        this.otpRepository = otpRepository;
        this.tokenHashService = tokenHashService;
        this.otpProvider = otpProvider;
        this.rateLimitService = rateLimitService;
        this.expirySeconds = expirySeconds;
        this.maxAttempts = maxAttempts;
        this.resendCooldownSeconds = resendCooldownSeconds;
        this.devExposeInResponse = devExposeInResponse;
        this.environment = environment;
    }

    @Transactional
    public OtpDispatchResultDto issueOtp(User user, String destination, OtpPurpose purpose, boolean enforceCooldown) {
        String domain = "otp:issue:" + purpose;
        rateLimitService.checkAndIncrement(domain + ":" + rateLimitService.hashIdentifier(domain, destination), 5, Duration.ofMinutes(15));

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        var existingOpt = otpRepository
                .findTopByDestinationAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(destination, purpose);

        if (existingOpt.isPresent()) {
            OtpVerification existing = existingOpt.get();
            if (enforceCooldown && existing.getResendAvailableAt().isAfter(now)) {
                throw new AuthException(HttpStatus.TOO_MANY_REQUESTS,
                        "Please wait before requesting another verification code");
            }
            existing.setConsumedAt(now);
            otpRepository.save(existing);
        }

        String rawOtp = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));

        OtpVerification otp = new OtpVerification();
        otp.setUser(user);
        otp.setDestination(destination);
        otp.setPurpose(purpose);
        otp.setOtpHash(tokenHashService.hash(rawOtp));
        otp.setExpiresAt(now.plusSeconds(expirySeconds));
        otp.setAttempts(0);
        otp.setResendAvailableAt(now.plusSeconds(resendCooldownSeconds));
        otpRepository.save(otp);

        otpProvider.sendOtp(destination, purpose, rawOtp);

        boolean exposeDevOtp = devExposeInResponse && "development".equalsIgnoreCase(environment);
        return new OtpDispatchResultDto(otpProvider.isMockAdapter(), exposeDevOtp ? rawOtp : null);
    }

    @Transactional(noRollbackFor = AuthException.class)
    public OtpVerification verifyAndConsumeOtp(String destination, OtpPurpose purpose, String rawOtp) {
        String domain = "otp:verify:" + purpose;
        rateLimitService.checkAndIncrement(domain + ":" + rateLimitService.hashIdentifier(domain, destination), 10, Duration.ofMinutes(15));

        OtpVerification otp = otpRepository
                .findTopByDestinationAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(destination, purpose)
                .orElseThrow(() -> new AuthException(HttpStatus.BAD_REQUEST, "Invalid or expired verification code"));

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        if (otp.getExpiresAt().isBefore(now)) {
            otp.setConsumedAt(now);
            otpRepository.save(otp);
            throw new AuthException(HttpStatus.BAD_REQUEST, "Verification code has expired");
        }

        if (otp.getAttempts() >= maxAttempts) {
            otp.setConsumedAt(now);
            otpRepository.save(otp);
            throw new AuthException(HttpStatus.TOO_MANY_REQUESTS,
                    "Maximum verification attempts exceeded. Please request a new code");
        }

        if (!tokenHashService.matches(rawOtp, otp.getOtpHash())) {
            otp.setAttempts(otp.getAttempts() + 1);
            if (otp.getAttempts() >= maxAttempts) {
                otp.setConsumedAt(now);
            }
            otpRepository.save(otp);
            throw new AuthException(HttpStatus.BAD_REQUEST, "Invalid verification code");
        }

        otp.setConsumedAt(now);
        return otpRepository.save(otp);
    }
}
