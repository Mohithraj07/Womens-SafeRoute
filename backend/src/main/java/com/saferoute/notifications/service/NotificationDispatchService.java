package com.saferoute.notifications.service;

import com.saferoute.contacts.entity.AvailabilityStatus;
import com.saferoute.contacts.entity.EmergencyContact;
import com.saferoute.contacts.entity.NotificationChannel;
import com.saferoute.notifications.entity.NotificationDispatchLog;
import com.saferoute.notifications.entity.NotificationDispatchStatus;
import com.saferoute.notifications.repository.NotificationDispatchLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Development mock notification dispatcher for Phase 2 contact workflows.
 * Does NOT deliver real SMS, email, or push messages. Never logs or persists
 * plaintext OTPs, invitation tokens, unmasked destinations, or raw provider errors.
 */
@Service
public class NotificationDispatchService {

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatchService.class);
    private static final String MOCK_PROVIDER = "DEV_MOCK_NOTIFICATION_ADAPTER";

    private final NotificationDispatchLogRepository logRepository;

    public NotificationDispatchService(NotificationDispatchLogRepository logRepository) {
        this.logRepository = logRepository;
    }

    public boolean isMockAdapter() {
        return true;
    }

    @Transactional
    public void dispatchContactOtp(UUID ownerUserId, String normalizedPhone) {
        recordLog(ownerUserId, "CONTACT_VERIFICATION_OTP", "SMS",
                maskValue(normalizedPhone), NotificationDispatchStatus.MOCK_SENT, null);
        log.info("[DEV MOCK NOTIFICATION] Simulated contact OTP SMS for userId={} dest={}",
                ownerUserId, maskValue(normalizedPhone));
    }

    @Transactional
    public void dispatchContactInvitation(UUID ownerUserId, EmergencyContact contact) {
        NotificationChannel channel = contact.getPreferredChannel();
        if (channel == NotificationChannel.EMAIL || channel == NotificationChannel.ALL) {
            if (contact.getNormalizedEmail() == null || contact.getNormalizedEmail().isBlank()) {
                recordLog(ownerUserId, "CONTACT_INVITATION", "EMAIL",
                        "none", NotificationDispatchStatus.SKIPPED_CHANNEL_UNAVAILABLE, "EMAIL_MISSING");
            } else {
                recordLog(ownerUserId, "CONTACT_INVITATION", "EMAIL",
                        maskValue(contact.getNormalizedEmail()), NotificationDispatchStatus.MOCK_SENT, null);
            }
        }
        if (channel == NotificationChannel.SMS || channel == NotificationChannel.ALL) {
            recordLog(ownerUserId, "CONTACT_INVITATION", "SMS",
                    maskValue(contact.getNormalizedPhoneNumber()), NotificationDispatchStatus.MOCK_SENT, null);
        }
        if (channel == NotificationChannel.PUSH) {
            // Contacts do not have a registered device push token at invitation time; fall back to mock SMS log
            recordLog(ownerUserId, "CONTACT_INVITATION", "PUSH",
                    maskValue(contact.getNormalizedPhoneNumber()), NotificationDispatchStatus.SKIPPED_CHANNEL_UNAVAILABLE,
                    "CONTACT_DEVICE_NOT_REGISTERED");
            recordLog(ownerUserId, "CONTACT_INVITATION", "SMS",
                    maskValue(contact.getNormalizedPhoneNumber()), NotificationDispatchStatus.MOCK_SENT, null);
        }
    }

    /**
     * Evaluates whether a contact can receive a notification for a given event.
     * Emergency SOS is NEVER suppressed by availability_status (DND/UNAVAILABLE).
     */
    public boolean shouldNotifyForEvent(EmergencyContact contact, boolean isEmergencySos) {
        if (!contact.isActive()) {
            return false;
        }
        if (isEmergencySos) {
            return contact.isNotifyOnSos();
        }
        return contact.getAvailabilityStatus() != AvailabilityStatus.DO_NOT_DISTURB
                && contact.getAvailabilityStatus() != AvailabilityStatus.UNAVAILABLE;
    }

    private void recordLog(
            UUID userId,
            String eventType,
            String channel,
            String maskedDest,
            NotificationDispatchStatus status,
            String sanitizedErrorCode) {
        NotificationDispatchLog entry = new NotificationDispatchLog();
        entry.setUserId(userId);
        entry.setEventType(eventType);
        entry.setChannel(channel);
        entry.setDestinationMasked(maskedDest);
        entry.setStatus(status);
        entry.setProviderName(MOCK_PROVIDER);
        entry.setSanitizedErrorCode(sanitizedErrorCode);
        logRepository.save(entry);
    }

    private String maskValue(String raw) {
        if (raw == null || raw.length() <= 4) {
            return "****";
        }
        return raw.substring(0, 2) + "****" + raw.substring(raw.length() - 2);
    }
}
