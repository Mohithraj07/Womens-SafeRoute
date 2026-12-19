package com.saferoute.contacts;

import com.saferoute.auth.service.RateLimitService;
import com.saferoute.auth.service.TokenHashService;
import com.saferoute.contacts.dto.RespondInvitationRequest;
import com.saferoute.contacts.entity.ConsentStatus;
import com.saferoute.contacts.entity.ContactInvitation;
import com.saferoute.contacts.entity.ContactVerification;
import com.saferoute.contacts.entity.EmergencyContact;
import com.saferoute.contacts.entity.InvitationAction;
import com.saferoute.contacts.entity.InvitationStatus;
import com.saferoute.contacts.entity.VerificationStatus;
import com.saferoute.contacts.exception.ContactException;
import com.saferoute.contacts.mapper.ContactMapper;
import com.saferoute.contacts.repository.ContactInvitationRepository;
import com.saferoute.contacts.repository.ContactVerificationRepository;
import com.saferoute.contacts.repository.EmergencyContactRepository;
import com.saferoute.contacts.service.ContactInvitationService;
import com.saferoute.contacts.service.ContactVerificationService;
import com.saferoute.notifications.repository.NotificationDispatchLogRepository;
import com.saferoute.notifications.service.NotificationDispatchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContactVerificationAndInvitationTest {

    @Mock
    private EmergencyContactRepository contactRepository;
    @Mock
    private ContactVerificationRepository verificationRepository;
    @Mock
    private ContactInvitationRepository invitationRepository;
    @Mock
    private NotificationDispatchLogRepository dispatchLogRepository;

    private TokenHashService tokenHashService;
    private ContactVerificationService verificationService;
    private ContactInvitationService invitationService;

    @BeforeEach
    void setUp() {
        tokenHashService = new TokenHashService("test-pepper-at-least-32-bytes-long!");
        NotificationDispatchService dispatchService = new NotificationDispatchService(dispatchLogRepository);
        ContactMapper mapper = new ContactMapper();

        verificationService = new ContactVerificationService(
                contactRepository, verificationRepository, tokenHashService,
                new RateLimitService(null, "development"), dispatchService, mapper,
                300, 5, 60, true, "development");

        invitationService = new ContactInvitationService(
                contactRepository, invitationRepository, tokenHashService,
                new RateLimitService(null, "development"), dispatchService, mapper,
                72, true, "development");
    }

    @Test
    void enforcesOtpCooldownAndExpiry() {
        UUID ownerId = UUID.randomUUID();
        UUID contactId = UUID.randomUUID();
        EmergencyContact contact = new EmergencyContact();
        contact.setId(contactId);
        contact.setOwnerUserId(ownerId);
        contact.setActive(true);
        contact.setNormalizedPhoneNumber("+919876543210");

        ContactVerification activeOtp = new ContactVerification();
        activeOtp.setResendAvailableAt(OffsetDateTime.now(ZoneOffset.UTC).plusSeconds(45));
        activeOtp.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(5));
        activeOtp.setOtpHash(tokenHashService.hash("123456"));

        when(contactRepository.findByIdAndOwnerUserId(contactId, ownerId)).thenReturn(Optional.of(contact));
        when(verificationRepository.findLatestUnconsumedForUpdate(contactId, ownerId))
                .thenReturn(Optional.of(activeOtp));

        ContactException cooldownEx = assertThrows(ContactException.class,
                () -> verificationService.sendOtp(ownerId, contactId));
        assertEquals(429, cooldownEx.getStatus().value());

        ContactException expiredEx = assertThrows(ContactException.class,
                () -> verificationService.confirmOtp(ownerId, contactId, "123456"));
        assertEquals(400, expiredEx.getStatus().value());
        assertEquals(VerificationStatus.FAILED, contact.getVerificationStatus());
    }

    @Test
    void invitationAcceptAndConsentRevokeRemainIndependentOfVerification() {
        UUID ownerId = UUID.randomUUID();
        UUID contactId = UUID.randomUUID();
        EmergencyContact contact = new EmergencyContact();
        contact.setId(contactId);
        contact.setOwnerUserId(ownerId);
        contact.setActive(true);
        contact.setVerificationStatus(VerificationStatus.UNVERIFIED);
        contact.setConsentStatus(ConsentStatus.PENDING);

        ContactInvitation invitation = new ContactInvitation();
        invitation.setContactId(contactId);
        invitation.setOwnerUserId(ownerId);
        invitation.setInvitationTokenHash(tokenHashService.hash("raw-invite-token"));
        invitation.setStatus(InvitationStatus.PENDING);
        invitation.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusHours(72));

        when(invitationRepository.findByInvitationTokenHashForUpdate(tokenHashService.hash("raw-invite-token")))
                .thenReturn(Optional.of(invitation));
        when(contactRepository.findByIdAndOwnerUserId(contactId, ownerId)).thenReturn(Optional.of(contact));
        when(contactRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        invitationService.respondToInvitation(
                new RespondInvitationRequest("raw-invite-token", InvitationAction.ACCEPT), "127.0.0.1");

        assertEquals(InvitationStatus.ACCEPTED, invitation.getStatus());
        assertEquals(ConsentStatus.ACCEPTED, contact.getConsentStatus());
        assertEquals(VerificationStatus.UNVERIFIED, contact.getVerificationStatus());

        var revoked = invitationService.revokeConsent(ownerId, contactId);
        assertEquals(ConsentStatus.REVOKED, revoked.consentStatus());
    }
}
