package com.saferoute.contacts.service;

import com.saferoute.auth.service.RateLimitService;
import com.saferoute.auth.service.TokenHashService;
import com.saferoute.common.exception.ResourceNotFoundException;
import com.saferoute.contacts.dto.ContactInvitationResultDto;
import com.saferoute.contacts.dto.EmergencyContactDto;
import com.saferoute.contacts.dto.RespondInvitationRequest;
import com.saferoute.contacts.entity.ConsentStatus;
import com.saferoute.contacts.entity.ContactInvitation;
import com.saferoute.contacts.entity.EmergencyContact;
import com.saferoute.contacts.entity.InvitationAction;
import com.saferoute.contacts.entity.InvitationStatus;
import com.saferoute.contacts.exception.ContactException;
import com.saferoute.contacts.mapper.ContactMapper;
import com.saferoute.contacts.repository.ContactInvitationRepository;
import com.saferoute.contacts.repository.EmergencyContactRepository;
import com.saferoute.notifications.service.NotificationDispatchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;

@Service
public class ContactInvitationService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String GENERIC_INVALID_INVITE_MSG = "Invitation is invalid or has expired";

    private final EmergencyContactRepository contactRepository;
    private final ContactInvitationRepository invitationRepository;
    private final TokenHashService tokenHashService;
    private final RateLimitService rateLimitService;
    private final NotificationDispatchService notificationDispatchService;
    private final ContactMapper contactMapper;
    private final long invitationExpiryHours;

    @Autowired(required = false)
    private ApplicationEventPublisher eventPublisher;
    private final boolean devExposeInResponse;
    private final String environment;

    public ContactInvitationService(
            EmergencyContactRepository contactRepository,
            ContactInvitationRepository invitationRepository,
            TokenHashService tokenHashService,
            RateLimitService rateLimitService,
            NotificationDispatchService notificationDispatchService,
            ContactMapper contactMapper,
            @Value("${saferoute.contacts.invitation-expiry-hours:72}") long invitationExpiryHours,
            @Value("${saferoute.otp.dev-expose-in-response:false}") boolean devExposeInResponse,
            @Value("${saferoute.environment:development}") String environment) {
        this.contactRepository = contactRepository;
        this.invitationRepository = invitationRepository;
        this.tokenHashService = tokenHashService;
        this.rateLimitService = rateLimitService;
        this.notificationDispatchService = notificationDispatchService;
        this.contactMapper = contactMapper;
        this.invitationExpiryHours = invitationExpiryHours;
        this.devExposeInResponse = devExposeInResponse;
        this.environment = environment;
    }

    @Transactional
    public ContactInvitationResultDto sendInvitation(UUID ownerUserId, UUID contactId) {
        EmergencyContact contact = contactRepository.findByIdAndOwnerUserId(contactId, ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Emergency contact not found"));

        if (!contact.isActive()) {
            throw new ContactException(HttpStatus.BAD_REQUEST, "Cannot invite an inactive contact");
        }

        rateLimitService.checkAndIncrement(
                "contact:invite:send:" + ownerUserId + ":" + contactId, 5, Duration.ofMinutes(15));

        invitationRepository.cancelPendingForContact(
                contactId, ownerUserId, InvitationStatus.PENDING, InvitationStatus.CANCELLED);

        byte[] tokenBytes = new byte[32];
        SECURE_RANDOM.nextBytes(tokenBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        ContactInvitation invitation = new ContactInvitation();
        invitation.setContactId(contactId);
        invitation.setOwnerUserId(ownerUserId);
        invitation.setInvitationTokenHash(tokenHashService.hash(rawToken));
        invitation.setStatus(InvitationStatus.PENDING);
        invitation.setExpiresAt(now.plusHours(invitationExpiryHours));
        invitation = invitationRepository.save(invitation);

        if (contact.getConsentStatus() == ConsentStatus.DECLINED
                || contact.getConsentStatus() == ConsentStatus.REVOKED) {
            contact.setConsentStatus(ConsentStatus.PENDING);
            contact.setConsentRespondedAt(null);
            contactRepository.save(contact);
        }

        notificationDispatchService.dispatchContactInvitation(ownerUserId, contact);

        boolean exposeDev = devExposeInResponse && "development".equalsIgnoreCase(environment);
        return new ContactInvitationResultDto(
                invitation.getId(),
                contactId,
                invitation.getStatus(),
                contact.getConsentStatus(),
                invitation.getExpiresAt(),
                notificationDispatchService.isMockAdapter(),
                exposeDev ? rawToken : null
        );
    }

    @Transactional(noRollbackFor = ContactException.class)
    public void respondToInvitation(RespondInvitationRequest request, String clientIp) {
        String tokenHash = tokenHashService.hash(request.token().trim());
        String rateKey = "contact:invite:respond:" + (clientIp != null ? clientIp : "unknown");
        rateLimitService.checkAndIncrement(rateKey, 20, Duration.ofMinutes(15));

        ContactInvitation invitation = invitationRepository.findByInvitationTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new ContactException(HttpStatus.BAD_REQUEST, GENERIC_INVALID_INVITE_MSG));

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new ContactException(HttpStatus.BAD_REQUEST, GENERIC_INVALID_INVITE_MSG);
        }
        if (invitation.getExpiresAt().isBefore(now)) {
            invitation.setStatus(InvitationStatus.EXPIRED);
            invitationRepository.save(invitation);
            throw new ContactException(HttpStatus.BAD_REQUEST, GENERIC_INVALID_INVITE_MSG);
        }

        EmergencyContact contact = contactRepository
                .findByIdAndOwnerUserId(invitation.getContactId(), invitation.getOwnerUserId())
                .orElseThrow(() -> new ContactException(HttpStatus.BAD_REQUEST, GENERIC_INVALID_INVITE_MSG));

        if (!contact.isActive()) {
            invitation.setStatus(InvitationStatus.CANCELLED);
            invitationRepository.save(invitation);
            throw new ContactException(HttpStatus.BAD_REQUEST, GENERIC_INVALID_INVITE_MSG);
        }

        boolean accepted = request.action() == InvitationAction.ACCEPT;
        invitation.setStatus(accepted ? InvitationStatus.ACCEPTED : InvitationStatus.DECLINED);
        invitation.setRespondedAt(now);
        invitationRepository.save(invitation);

        contact.setConsentStatus(accepted ? ConsentStatus.ACCEPTED : ConsentStatus.DECLINED);
        contact.setConsentRespondedAt(now);
        contactRepository.save(contact);
    }

    @Transactional
    public EmergencyContactDto revokeConsent(UUID ownerUserId, UUID contactId) {
        EmergencyContact contact = contactRepository.findByIdAndOwnerUserId(contactId, ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Emergency contact not found"));

        invitationRepository.cancelPendingForContact(
                contactId, ownerUserId, InvitationStatus.PENDING, InvitationStatus.CANCELLED);

        contact.setConsentStatus(ConsentStatus.REVOKED);
        contact.setConsentRespondedAt(OffsetDateTime.now(ZoneOffset.UTC));
        contact = contactRepository.save(contact);

        if (eventPublisher != null) {
            eventPublisher.publishEvent(new ContactConsentRevokedEvent(contactId));
        }

        return contactMapper.toDto(contact);
    }
}
