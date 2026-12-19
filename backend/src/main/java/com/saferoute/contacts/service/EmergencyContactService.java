package com.saferoute.contacts.service;

import com.saferoute.auth.validation.InputNormalizer;
import com.saferoute.common.exception.ResourceNotFoundException;
import com.saferoute.contacts.dto.CreateContactRequest;
import com.saferoute.contacts.dto.EmergencyContactDto;
import com.saferoute.contacts.dto.ReorderPrioritiesRequest;
import com.saferoute.contacts.dto.UpdateContactRequest;
import com.saferoute.contacts.entity.EmergencyContact;
import com.saferoute.contacts.entity.InvitationStatus;
import com.saferoute.contacts.entity.NotificationChannel;
import com.saferoute.contacts.entity.PriorityTier;
import com.saferoute.contacts.entity.VerificationStatus;
import com.saferoute.contacts.exception.ContactException;
import com.saferoute.contacts.mapper.ContactMapper;
import com.saferoute.contacts.repository.ContactInvitationRepository;
import com.saferoute.contacts.repository.ContactVerificationRepository;
import com.saferoute.contacts.repository.EmergencyContactRepository;
import com.saferoute.contacts.validation.PhoneNumberNormalizer;
import com.saferoute.users.entity.User;
import com.saferoute.users.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class EmergencyContactService {

    private final EmergencyContactRepository contactRepository;
    private final ContactVerificationRepository verificationRepository;
    private final ContactInvitationRepository invitationRepository;
    private final UserRepository userRepository;
    private final ContactMapper contactMapper;
    private final int maxActiveContactsPerUser;

    public EmergencyContactService(
            EmergencyContactRepository contactRepository,
            ContactVerificationRepository verificationRepository,
            ContactInvitationRepository invitationRepository,
            UserRepository userRepository,
            ContactMapper contactMapper,
            @Value("${saferoute.contacts.max-per-user:10}") int maxActiveContactsPerUser) {
        this.contactRepository = contactRepository;
        this.verificationRepository = verificationRepository;
        this.invitationRepository = invitationRepository;
        this.userRepository = userRepository;
        this.contactMapper = contactMapper;
        this.maxActiveContactsPerUser = maxActiveContactsPerUser;
    }

    @Transactional
    public EmergencyContactDto createContact(UUID ownerUserId, CreateContactRequest request) {
        User owner = userRepository.findByIdForUpdate(ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        List<EmergencyContact> existing = contactRepository.findAllByOwnerUserIdForUpdate(ownerUserId);
        long activeCount = existing.stream().filter(EmergencyContact::isActive).count();
        if (activeCount >= maxActiveContactsPerUser) {
            throw new ContactException(HttpStatus.BAD_REQUEST,
                    "Maximum of " + maxActiveContactsPerUser + " active emergency contacts allowed");
        }

        String normalizedPhone = PhoneNumberNormalizer.normalize(request.phoneNumber());
        if (normalizedPhone.equals(owner.getNormalizedMobileNumber())) {
            throw new ContactException(HttpStatus.BAD_REQUEST,
                    "You cannot add your own mobile number as an emergency contact");
        }
        if (existing.stream().anyMatch(c -> c.getNormalizedPhoneNumber().equals(normalizedPhone))) {
            throw new ContactException(HttpStatus.CONFLICT,
                    "An emergency contact with this phone number already exists");
        }

        String rawEmail = request.email() != null && !request.email().isBlank() ? request.email().trim() : null;
        String normalizedEmail = rawEmail != null ? InputNormalizer.normalizeEmail(rawEmail) : null;
        NotificationChannel channel = request.preferredChannel() != null
                ? request.preferredChannel() : NotificationChannel.SMS;
        validateChannelAndEmail(channel, normalizedEmail);

        EmergencyContact contact = new EmergencyContact();
        contact.setOwnerUserId(ownerUserId);
        contact.setFullName(request.fullName().trim());
        contact.setRelationship(request.relationship().trim());
        contact.setPhoneNumber(normalizedPhone);
        contact.setNormalizedPhoneNumber(normalizedPhone);
        contact.setEmail(rawEmail);
        contact.setNormalizedEmail(normalizedEmail);
        contact.setPriorityTier(request.priorityTier());
        contact.setNotifyOnSos(request.notifyOnSos() == null || request.notifyOnSos());
        contact.setNotifyOnJourney(request.notifyOnJourney() != null && request.notifyOnJourney());
        contact.setNotifyOnMissedCheckin(request.notifyOnMissedCheckin() == null || request.notifyOnMissedCheckin());
        contact.setPreferredChannel(channel);
        contact.setActive(true);
        // Temporary placeholder before recompactActiveContacts assigns final contiguous order
        contact.setPriorityOrder(existing.size() + 1);

        List<EmergencyContact> updatedList = new ArrayList<>(existing);
        updatedList.add(contact);
        recompactActiveContacts(updatedList);

        contact = contactRepository.save(contact);
        contactRepository.saveAll(existing);
        return contactMapper.toDto(contact);
    }

    @Transactional(readOnly = true)
    public List<EmergencyContactDto> listContacts(UUID ownerUserId) {
        return contactRepository
                .findAllByOwnerUserIdOrderByActiveDescPriorityOrderAscCreatedAtAsc(ownerUserId)
                .stream()
                .map(contactMapper::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public EmergencyContactDto getContact(UUID ownerUserId, UUID contactId) {
        EmergencyContact contact = contactRepository.findByIdAndOwnerUserId(contactId, ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Emergency contact not found"));
        return contactMapper.toDto(contact);
    }

    @Transactional
    public EmergencyContactDto updateContact(UUID ownerUserId, UUID contactId, UpdateContactRequest request) {
        User owner = userRepository.findByIdForUpdate(ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        List<EmergencyContact> allContacts = contactRepository.findAllByOwnerUserIdForUpdate(ownerUserId);
        EmergencyContact contact = allContacts.stream()
                .filter(c -> c.getId().equals(contactId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Emergency contact not found"));

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        if (request.fullName() != null && !request.fullName().isBlank()) {
            contact.setFullName(request.fullName().trim());
        }
        if (request.relationship() != null && !request.relationship().isBlank()) {
            contact.setRelationship(request.relationship().trim());
        }
        if (request.phoneNumber() != null && !request.phoneNumber().isBlank()) {
            String normalizedPhone = PhoneNumberNormalizer.normalize(request.phoneNumber());
            if (normalizedPhone.equals(owner.getNormalizedMobileNumber())) {
                throw new ContactException(HttpStatus.BAD_REQUEST,
                        "You cannot use your own mobile number as an emergency contact");
            }
            boolean duplicate = allContacts.stream()
                    .anyMatch(c -> !c.getId().equals(contactId) && c.getNormalizedPhoneNumber().equals(normalizedPhone));
            if (duplicate) {
                throw new ContactException(HttpStatus.CONFLICT,
                        "Another emergency contact already uses this phone number");
            }
            if (!normalizedPhone.equals(contact.getNormalizedPhoneNumber())) {
                contact.setPhoneNumber(normalizedPhone);
                contact.setNormalizedPhoneNumber(normalizedPhone);
                contact.setVerificationStatus(VerificationStatus.UNVERIFIED);
                contact.setVerifiedAt(null);
                verificationRepository.invalidatePendingForContact(contactId, ownerUserId, now);
            }
        }
        if (request.email() != null) {
            if (request.email().isBlank()) {
                contact.setEmail(null);
                contact.setNormalizedEmail(null);
            } else {
                String trimmed = request.email().trim();
                contact.setEmail(trimmed);
                contact.setNormalizedEmail(InputNormalizer.normalizeEmail(trimmed));
            }
        }
        if (request.preferredChannel() != null) {
            contact.setPreferredChannel(request.preferredChannel());
        }
        validateChannelAndEmail(contact.getPreferredChannel(), contact.getNormalizedEmail());

        if (request.availabilityStatus() != null) {
            contact.setAvailabilityStatus(request.availabilityStatus());
        }
        if (request.notifyOnSos() != null) {
            contact.setNotifyOnSos(request.notifyOnSos());
        }
        if (request.notifyOnJourney() != null) {
            contact.setNotifyOnJourney(request.notifyOnJourney());
        }
        if (request.notifyOnMissedCheckin() != null) {
            contact.setNotifyOnMissedCheckin(request.notifyOnMissedCheckin());
        }

        boolean needsRecompact = false;
        if (request.priorityTier() != null && request.priorityTier() != contact.getPriorityTier()) {
            contact.setPriorityTier(request.priorityTier());
            needsRecompact = true;
        }
        if (request.active() != null && request.active() != contact.isActive()) {
            if (request.active()) {
                long activeCount = allContacts.stream().filter(EmergencyContact::isActive).count();
                if (activeCount >= maxActiveContactsPerUser) {
                    throw new ContactException(HttpStatus.BAD_REQUEST,
                            "Maximum of " + maxActiveContactsPerUser + " active emergency contacts allowed");
                }
                contact.setActive(true);
            } else {
                contact.setActive(false);
                contact.setPriorityOrder(null);
                verificationRepository.invalidatePendingForContact(contactId, ownerUserId, now);
                invitationRepository.cancelPendingForContact(
                        contactId, ownerUserId, InvitationStatus.PENDING, InvitationStatus.CANCELLED);
            }
            needsRecompact = true;
        }

        if (needsRecompact) {
            recompactActiveContacts(allContacts);
            contactRepository.saveAll(allContacts);
        } else {
            contactRepository.save(contact);
        }

        return contactMapper.toDto(contact);
    }

    @Transactional
    public void deleteContact(UUID ownerUserId, UUID contactId) {
        userRepository.findByIdForUpdate(ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        List<EmergencyContact> allContacts = contactRepository.findAllByOwnerUserIdForUpdate(ownerUserId);
        EmergencyContact target = allContacts.stream()
                .filter(c -> c.getId().equals(contactId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Emergency contact not found"));

        allContacts.remove(target);
        contactRepository.delete(target);
        contactRepository.flush();

        recompactActiveContacts(allContacts);
        contactRepository.saveAll(allContacts);
    }

    @Transactional
    public List<EmergencyContactDto> reorderPriorities(UUID ownerUserId, ReorderPrioritiesRequest request) {
        userRepository.findByIdForUpdate(ownerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        List<EmergencyContact> allContacts = contactRepository.findAllByOwnerUserIdForUpdate(ownerUserId);
        Map<UUID, EmergencyContact> activeById = allContacts.stream()
                .filter(EmergencyContact::isActive)
                .collect(Collectors.toMap(EmergencyContact::getId, Function.identity()));

        List<UUID> orderedIds = request.orderedContactIds();
        Set<UUID> uniqueIds = new HashSet<>(orderedIds);
        if (uniqueIds.size() != orderedIds.size() || !uniqueIds.equals(activeById.keySet())) {
            throw new ContactException(HttpStatus.BAD_REQUEST,
                    "orderedContactIds must contain every active emergency contact exactly once");
        }

        boolean seenSecondary = false;
        for (int i = 0; i < orderedIds.size(); i++) {
            EmergencyContact contact = activeById.get(orderedIds.get(i));
            if (contact.getPriorityTier() == PriorityTier.SECONDARY) {
                seenSecondary = true;
            } else if (seenSecondary) {
                throw new ContactException(HttpStatus.BAD_REQUEST,
                        "All PRIMARY contacts must precede SECONDARY contacts in priority order");
            }
            contact.setPriorityOrder(i + 1);
        }

        contactRepository.saveAll(activeById.values());
        return orderedIds.stream()
                .map(id -> contactMapper.toDto(activeById.get(id)))
                .toList();
    }

    private void recompactActiveContacts(List<EmergencyContact> contacts) {
        List<EmergencyContact> primaries = new ArrayList<>();
        List<EmergencyContact> secondaries = new ArrayList<>();
        for (EmergencyContact c : contacts) {
            if (!c.isActive()) {
                c.setPriorityOrder(null);
            } else if (c.getPriorityTier() == PriorityTier.PRIMARY) {
                primaries.add(c);
            } else {
                secondaries.add(c);
            }
        }
        int order = 1;
        for (EmergencyContact c : primaries) {
            c.setPriorityOrder(order++);
        }
        for (EmergencyContact c : secondaries) {
            c.setPriorityOrder(order++);
        }
    }

    private void validateChannelAndEmail(NotificationChannel channel, String normalizedEmail) {
        if (channel == NotificationChannel.EMAIL && (normalizedEmail == null || normalizedEmail.isBlank())) {
            throw new ContactException(HttpStatus.BAD_REQUEST,
                    "An email address is required when preferred channel is EMAIL");
        }
    }
}
