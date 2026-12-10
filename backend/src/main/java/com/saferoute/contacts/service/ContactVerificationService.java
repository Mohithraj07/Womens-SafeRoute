package com.saferoute.contacts.service;

import com.saferoute.auth.dto.OtpDispatchResultDto;
import com.saferoute.auth.service.RateLimitService;
import com.saferoute.auth.service.TokenHashService;
import com.saferoute.common.exception.ResourceNotFoundException;
import com.saferoute.contacts.dto.EmergencyContactDto;
import com.saferoute.contacts.entity.ContactVerification;
import com.saferoute.contacts.entity.EmergencyContact;
import com.saferoute.contacts.entity.VerificationStatus;
import com.saferoute.contacts.exception.ContactException;
import com.saferoute.contacts.mapper.ContactMapper;
import com.saferoute.contacts.repository.ContactVerificationRepository;
import com.saferoute.contacts.repository.EmergencyContactRepository;
import com.saferoute.notifications.service.NotificationDispatchService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Service
public class ContactVerificationService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final EmergencyContactRepository contactRepository;
    private final ContactVerificationRepository verificationRepository;
    private final TokenHashService tokenHashService;
    private final RateLimitService rateLimitService;
    private final NotificationDispatchService notificationDispatchService;
    private final ContactMapper contactMapper;
    private final long expirySeconds;
    private final int maxAttempts;
    private final long resendCooldownSeconds;
    private final boolean devExposeInResponse;
    private final String environment;

    public ContactVerificationService(
            EmergencyContactRepository contactRepository,
            ContactVerificationRepository verificationRepository,
            TokenHashService tokenHashService,
            RateLimitService rateLimitService,
            NotificationDispatchService notificationDispatchService,
            ContactMapper contactMapper,
            @Value("${saferoute.contacts.otp.expiry-seconds:300}") long expirySeconds,
            @Value("${saferoute.contacts.otp.max-attempts:5}") int maxAttempts,
            @Value("${saferoute.contacts.otp.resend-cooldown-seconds:60}") long resendCooldownSeconds,
            @Value("${saferoute.otp.dev-expose-in-response:false}") boolean devExposeInResponse,
            @Value("${saferoute.environment:development}") String environment) {
        this.contactRepository = contactRepository;
        this.verificationRepository = verificationRepository;
        this.tokenHashService = tokenHashService;
        this.rateLimitService = rateLimitService;
        this.notificationDispatchService = notificationDispatchService;
        this.contactMapper = contactMapper;
        this.expirySeconds = expirySeconds;
        this.maxAttempts = maxAttempts;
        this.resendCooldownSeconds = resendCooldownSeconds;
        this.devExposeInResponse = devExposeInResponse;
        this.environment = environment;
    }

    @Transactional
    public OtpDispatchResultDto sendOtp(UUID ownerUserId, UUID contactId) {
        EmergencyContact contact = contactRepository.findByIdAndOwnerUserId(contactId, ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Emergency contact not found"));

        if (!contact.isActive()) {
            throw new ContactException(HttpStatus.BAD_REQUEST, "Cannot verify an inactive contact");
        }

        rateLimitService.checkAndIncrement(
                "contact:otp:send:" + ownerUserId + ":" + contactId, 5, Duration.ofMinutes(15));

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        var existingOpt = verificationRepository.findLatestUnconsumedForUpdate(contactId, ownerUserId);
        if (existingOpt.isPresent() && existingOpt.get().getResendAvailableAt().isAfter(now)) {
            throw new ContactException(HttpStatus.TOO_MANY_REQUESTS,
                    "Please wait before requesting another verification code");
        }

        verificationRepository.invalidatePendingForContact(contactId, ownerUserId, now);

        String rawOtp = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        ContactVerification verification = new ContactVerification();
        verification.setContactId(contactId);
        verification.setOwnerUserId(ownerUserId);
        verification.setNormalizedPhoneNumber(contact.getNormalizedPhoneNumber());
        verification.setOtpHash(tokenHashService.hash(rawOtp));
        verification.setExpiresAt(now.plusSeconds(expirySeconds));
        verification.setAttempts(0);
        verification.setResendAvailableAt(now.plusSeconds(resendCooldownSeconds));
        verificationRepository.save(verification);

        contact.setVerificationStatus(VerificationStatus.PENDING);
        contactRepository.save(contact);

        notificationDispatchService.dispatchContactOtp(ownerUserId, contact.getNormalizedPhoneNumber());

        boolean exposeDevOtp = devExposeInResponse && "development".equalsIgnoreCase(environment);
        return new OtpDispatchResultDto(notificationDispatchService.isMockAdapter(), exposeDevOtp ? rawOtp : null);
    }

    @Transactional(noRollbackFor = ContactException.class)
    public EmergencyContactDto confirmOtp(UUID ownerUserId, UUID contactId, String rawOtp) {
        EmergencyContact contact = contactRepository.findByIdAndOwnerUserId(contactId, ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Emergency contact not found"));

        if (!contact.isActive()) {
            throw new ContactException(HttpStatus.BAD_REQUEST, "Cannot verify an inactive contact");
        }

        rateLimitService.checkAndIncrement(
                "contact:otp:verify:" + ownerUserId + ":" + contactId, 10, Duration.ofMinutes(15));

        ContactVerification verification = verificationRepository
                .findLatestUnconsumedForUpdate(contactId, ownerUserId)
                .orElseThrow(() -> new ContactException(HttpStatus.BAD_REQUEST, "Invalid or expired verification code"));

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        if (verification.getExpiresAt().isBefore(now)) {
            verification.setConsumedAt(now);
            verificationRepository.save(verification);
            contact.setVerificationStatus(VerificationStatus.FAILED);
            contactRepository.save(contact);
            throw new ContactException(HttpStatus.BAD_REQUEST, "Verification code has expired");
        }

        if (verification.getAttempts() >= maxAttempts) {
            verification.setConsumedAt(now);
            verificationRepository.save(verification);
            contact.setVerificationStatus(VerificationStatus.FAILED);
            contactRepository.save(contact);
            throw new ContactException(HttpStatus.TOO_MANY_REQUESTS,
                    "Maximum verification attempts exceeded. Please request a new code");
        }

        if (!tokenHashService.matches(rawOtp, verification.getOtpHash())) {
            verification.setAttempts(verification.getAttempts() + 1);
            if (verification.getAttempts() >= maxAttempts) {
                verification.setConsumedAt(now);
                contact.setVerificationStatus(VerificationStatus.FAILED);
                contactRepository.save(contact);
            }
            verificationRepository.save(verification);
            throw new ContactException(HttpStatus.BAD_REQUEST, "Invalid verification code");
        }

        verification.setConsumedAt(now);
        verificationRepository.save(verification);

        contact.setVerificationStatus(VerificationStatus.VERIFIED);
        contact.setVerifiedAt(now);
        contact = contactRepository.save(contact);

        return contactMapper.toDto(contact);
    }
}
