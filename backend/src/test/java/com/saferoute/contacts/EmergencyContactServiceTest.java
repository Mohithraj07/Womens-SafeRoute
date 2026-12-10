package com.saferoute.contacts;

import com.saferoute.contacts.dto.CreateContactRequest;
import com.saferoute.contacts.dto.ReorderPrioritiesRequest;
import com.saferoute.contacts.dto.UpdateContactRequest;
import com.saferoute.contacts.entity.AvailabilityStatus;
import com.saferoute.contacts.entity.EmergencyContact;
import com.saferoute.contacts.entity.NotificationChannel;
import com.saferoute.contacts.entity.PriorityTier;
import com.saferoute.contacts.entity.VerificationStatus;
import com.saferoute.contacts.exception.ContactException;
import com.saferoute.contacts.mapper.ContactMapper;
import com.saferoute.contacts.repository.ContactInvitationRepository;
import com.saferoute.contacts.repository.ContactVerificationRepository;
import com.saferoute.contacts.repository.EmergencyContactRepository;
import com.saferoute.contacts.service.EmergencyContactService;
import com.saferoute.notifications.repository.NotificationDispatchLogRepository;
import com.saferoute.notifications.service.NotificationDispatchService;
import com.saferoute.users.entity.User;
import com.saferoute.users.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmergencyContactServiceTest {

    @Mock
    private EmergencyContactRepository contactRepository;
    @Mock
    private ContactVerificationRepository verificationRepository;
    @Mock
    private ContactInvitationRepository invitationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private NotificationDispatchLogRepository dispatchLogRepository;

    private EmergencyContactService contactService;
    private NotificationDispatchService notificationDispatchService;

    @BeforeEach
    void setUp() {
        contactService = new EmergencyContactService(
                contactRepository, verificationRepository, invitationRepository,
                userRepository, new ContactMapper(), 10);
        notificationDispatchService = new NotificationDispatchService(dispatchLogRepository);
    }

    @Test
    void enforcesMaxTenActiveContactsAndRejectsSelfPhone() {
        UUID ownerId = UUID.randomUUID();
        User owner = new User();
        owner.setId(ownerId);
        owner.setNormalizedMobileNumber("+919876500000");

        when(userRepository.findByIdForUpdate(ownerId)).thenReturn(Optional.of(owner));
        when(contactRepository.findAllByOwnerUserIdForUpdate(ownerId)).thenReturn(List.of());

        assertThrows(ContactException.class, () -> contactService.createContact(ownerId,
                new CreateContactRequest("Self", "OTHER", "+919876500000", null,
                        PriorityTier.PRIMARY, true, false, true, NotificationChannel.SMS)));

        List<EmergencyContact> tenActive = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            EmergencyContact c = new EmergencyContact();
            c.setId(UUID.randomUUID());
            c.setOwnerUserId(ownerId);
            c.setActive(true);
            c.setPriorityTier(PriorityTier.PRIMARY);
            c.setPriorityOrder(i + 1);
            c.setNormalizedPhoneNumber("+91987650001" + i);
            tenActive.add(c);
        }
        when(contactRepository.findAllByOwnerUserIdForUpdate(ownerId)).thenReturn(tenActive);

        ContactException ex = assertThrows(ContactException.class, () -> contactService.createContact(ownerId,
                new CreateContactRequest("Eleventh", "FRIEND", "+919876599999", null,
                        PriorityTier.SECONDARY, true, false, true, NotificationChannel.SMS)));
        assertTrue(ex.getMessage().contains("Maximum of 10"));
    }

    @Test
    void phoneChangeResetsVerificationAndDeactivationClearsPriority() {
        UUID ownerId = UUID.randomUUID();
        UUID contactId = UUID.randomUUID();
        User owner = new User();
        owner.setId(ownerId);
        owner.setNormalizedMobileNumber("+919876500000");

        EmergencyContact contact = new EmergencyContact();
        contact.setId(contactId);
        contact.setOwnerUserId(ownerId);
        contact.setFullName("Mom");
        contact.setRelationship("PARENT");
        contact.setPhoneNumber("+919876543210");
        contact.setNormalizedPhoneNumber("+919876543210");
        contact.setPriorityTier(PriorityTier.PRIMARY);
        contact.setPriorityOrder(1);
        contact.setVerificationStatus(VerificationStatus.VERIFIED);
        contact.setActive(true);

        when(userRepository.findByIdForUpdate(ownerId)).thenReturn(Optional.of(owner));
        when(contactRepository.findAllByOwnerUserIdForUpdate(ownerId)).thenReturn(List.of(contact));
        when(contactRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var updated = contactService.updateContact(ownerId, contactId,
                new UpdateContactRequest(null, null, "+919876543211", null,
                        null, null, null, null, null, null, null));
        assertEquals(VerificationStatus.UNVERIFIED, updated.verificationStatus());
        assertNull(updated.verifiedAt());
        verify(verificationRepository).invalidatePendingForContact(any(), any(), any());

        var deactivated = contactService.updateContact(ownerId, contactId,
                new UpdateContactRequest(null, null, null, null,
                        null, null, null, null, null, null, false));
        assertFalse(deactivated.active());
        assertNull(deactivated.priorityOrder());
    }

    @Test
    void rejectsSecondaryBeforePrimaryInReorderAndNeverSuppressesSosOnDnd() {
        UUID ownerId = UUID.randomUUID();
        User owner = new User();
        owner.setId(ownerId);

        EmergencyContact primary = new EmergencyContact();
        primary.setId(UUID.randomUUID());
        primary.setOwnerUserId(ownerId);
        primary.setPriorityTier(PriorityTier.PRIMARY);
        primary.setPriorityOrder(1);
        primary.setActive(true);

        EmergencyContact secondary = new EmergencyContact();
        secondary.setId(UUID.randomUUID());
        secondary.setOwnerUserId(ownerId);
        secondary.setPriorityTier(PriorityTier.SECONDARY);
        secondary.setPriorityOrder(2);
        secondary.setActive(true);
        secondary.setAvailabilityStatus(AvailabilityStatus.DO_NOT_DISTURB);
        secondary.setNotifyOnSos(true);

        when(userRepository.findByIdForUpdate(ownerId)).thenReturn(Optional.of(owner));
        when(contactRepository.findAllByOwnerUserIdForUpdate(ownerId)).thenReturn(List.of(primary, secondary));

        assertThrows(ContactException.class, () -> contactService.reorderPriorities(ownerId,
                new ReorderPrioritiesRequest(List.of(secondary.getId(), primary.getId()))));

        assertTrue(notificationDispatchService.shouldNotifyForEvent(secondary, true));
        assertFalse(notificationDispatchService.shouldNotifyForEvent(secondary, false));
    }
}
