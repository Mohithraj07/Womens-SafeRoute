package com.saferoute.sos.service;

import com.saferoute.common.exception.ResourceNotFoundException;
import com.saferoute.contacts.entity.EmergencyContact;
import com.saferoute.contacts.entity.NotificationChannel;
import com.saferoute.contacts.repository.EmergencyContactRepository;
import com.saferoute.incidents.entity.IncidentEvidenceHold;
import com.saferoute.incidents.repository.IncidentEvidenceHoldRepository;
import com.saferoute.journeys.repository.JourneyRepository;
import com.saferoute.notifications.entity.NotificationDispatchLog;
import com.saferoute.notifications.entity.NotificationDispatchStatus;
import com.saferoute.notifications.repository.NotificationDispatchLogRepository;
import com.saferoute.notifications.service.SmsGatewayAdapter;
import com.saferoute.sos.dto.ActivateSosRequest;
import com.saferoute.sos.dto.EmergencyResourcesResponse;
import com.saferoute.sos.dto.IndianEmergencyResourceDto;
import com.saferoute.sos.dto.NotificationHistoryItemDto;
import com.saferoute.sos.dto.SosDeliveryDto;
import com.saferoute.sos.dto.SosEventDto;
import com.saferoute.sos.dto.UserPushTokenDto;
import com.saferoute.sos.entity.SosDeliveryStatus;
import com.saferoute.sos.entity.SosEvent;
import com.saferoute.sos.entity.SosNotificationDelivery;
import com.saferoute.sos.entity.SosStatus;
import com.saferoute.sos.entity.UserPushToken;
import com.saferoute.sos.repository.SosEventRepository;
import com.saferoute.sos.repository.SosNotificationDeliveryRepository;
import com.saferoute.sos.repository.UserPushTokenRepository;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class SosService {

    private static final Logger log = LoggerFactory.getLogger(SosService.class);
    private static final int EVIDENCE_HOLD_RETENTION_DAYS = 90;
    private static final long RETRY_BASE_DELAY_SECONDS = 30L;
    private static final int MAX_AUTO_RETRIES = 3;

    private final SosEventRepository sosEventRepository;
    private final SosNotificationDeliveryRepository deliveryRepository;
    private final UserPushTokenRepository pushTokenRepository;
    private final EmergencyContactRepository contactRepository;
    private final JourneyRepository journeyRepository;
    private final IncidentEvidenceHoldRepository evidenceHoldRepository;
    private final NotificationDispatchLogRepository dispatchLogRepository;
    private final SmsGatewayAdapter smsGatewayAdapter;
    private final EmailDeliveryAdapter emailDeliveryAdapter;
    private final PushDeliveryAdapter pushDeliveryAdapter;

    public SosService(
            SosEventRepository sosEventRepository,
            SosNotificationDeliveryRepository deliveryRepository,
            UserPushTokenRepository pushTokenRepository,
            EmergencyContactRepository contactRepository,
            JourneyRepository journeyRepository,
            IncidentEvidenceHoldRepository evidenceHoldRepository,
            NotificationDispatchLogRepository dispatchLogRepository,
            SmsGatewayAdapter smsGatewayAdapter,
            EmailDeliveryAdapter emailDeliveryAdapter,
            PushDeliveryAdapter pushDeliveryAdapter) {
        this.sosEventRepository = sosEventRepository;
        this.deliveryRepository = deliveryRepository;
        this.pushTokenRepository = pushTokenRepository;
        this.contactRepository = contactRepository;
        this.journeyRepository = journeyRepository;
        this.evidenceHoldRepository = evidenceHoldRepository;
        this.dispatchLogRepository = dispatchLogRepository;
        this.smsGatewayAdapter = smsGatewayAdapter;
        this.emailDeliveryAdapter = emailDeliveryAdapter;
        this.pushDeliveryAdapter = pushDeliveryAdapter;
    }

    @Transactional
    public SosEventDto activateSos(UUID userId, ActivateSosRequest req) {
        validateCoordinates(req.latitude(), req.longitude(), req.accuracyMeters());

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (req.journeyId() != null) {
            journeyRepository.findByIdAndOwnerUserId(req.journeyId(), userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Journey not found"));
        }

        SosEvent event = new SosEvent();
        event.setUserId(userId);
        event.setJourneyId(req.journeyId());
        event.setStatus(SosStatus.ACTIVE);
        event.setTriggerSource(req.triggerSource() == null || req.triggerSource().isBlank()
                ? "MANUAL_BUTTON"
                : req.triggerSource().trim());
        event.setLatitude(req.latitude());
        event.setLongitude(req.longitude());
        event.setAccuracyMeters(req.accuracyMeters());
        event.setNote(req.note() == null || req.note().isBlank() ? null : req.note().trim());
        event.setActivatedAt(now);
        event = sosEventRepository.save(event);

        if (req.journeyId() != null) {
            IncidentEvidenceHold hold = new IncidentEvidenceHold();
            hold.setJourneyId(req.journeyId());
            hold.setOwnerUserId(userId);
            hold.setHoldType("SOS");
            hold.setReason("SOS activated (event " + event.getId() + ")");
            hold.setActive(true);
            hold.setRetainUntil(now.plusDays(EVIDENCE_HOLD_RETENTION_DAYS));
            hold.setCreatedBy(userId);
            hold = evidenceHoldRepository.save(hold);
            event.setEvidenceHoldId(hold.getId());
            event = sosEventRepository.save(event);
        }

        // CRITICAL: SOS is NEVER suppressed by AvailabilityStatus.DO_NOT_DISTURB or UNAVAILABLE.
        List<EmergencyContact> contacts = contactRepository
                .findAllByOwnerUserIdOrderByActiveDescPriorityOrderAscCreatedAtAsc(userId)
                .stream()
                .filter(c -> c.isActive() && c.isNotifyOnSos())
                .toList();

        List<UserPushToken> activePushTokens = pushTokenRepository.findByUserIdAndActiveTrue(userId);
        List<SosNotificationDelivery> deliveries = new ArrayList<>();
        for (EmergencyContact contact : contacts) {
            for (String channel : resolveChannels(contact.getPreferredChannel())) {
                String idempotencyKey = buildIdempotencyKey(event.getId(), contact.getId(), channel);
                if (deliveryRepository.existsByIdempotencyKey(idempotencyKey)) {
                    continue;
                }
                SosNotificationDelivery delivery = dispatchChannel(
                        event, contact, channel, idempotencyKey, activePushTokens, now);
                deliveries.add(delivery);
            }
        }

        log.info("SOS activated: sosId={}, userId={}, deliveries={}", event.getId(), userId, deliveries.size());
        return toEventDto(event, deliveries);
    }

    @Transactional
    public SosEventDto cancelSos(UUID userId, UUID sosId, String reason) {
        SosEvent event = sosEventRepository.findByIdAndUserId(sosId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("SOS event not found"));
        if (event.getStatus() == SosStatus.RESOLVED) {
            throw new IllegalArgumentException("Cannot cancel an already resolved SOS event");
        }
        if (event.getStatus() != SosStatus.CANCELLED) {
            event.setStatus(SosStatus.CANCELLED);
            event.setCancelledAt(OffsetDateTime.now(ZoneOffset.UTC));
        }
        if (reason != null && !reason.isBlank()) {
            event.setCancelReason(reason.trim());
        }
        event = sosEventRepository.save(event);
        List<SosNotificationDelivery> deliveries = deliveryRepository.findBySosEventIdOrderByCreatedAtAsc(sosId);
        return toEventDto(event, deliveries);
    }

    @Transactional
    public SosEventDto resolveSos(UUID userId, UUID sosId) {
        SosEvent event = sosEventRepository.findByIdAndUserId(sosId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("SOS event not found"));
        if (event.getStatus() == SosStatus.CANCELLED) {
            throw new IllegalArgumentException("Cannot resolve an already cancelled SOS event");
        }
        if (event.getStatus() != SosStatus.RESOLVED) {
            event.setStatus(SosStatus.RESOLVED);
            event.setResolvedAt(OffsetDateTime.now(ZoneOffset.UTC));
            event = sosEventRepository.save(event);
        }
        List<SosNotificationDelivery> deliveries = deliveryRepository.findBySosEventIdOrderByCreatedAtAsc(sosId);
        return toEventDto(event, deliveries);
    }

    @Transactional
    public SosEventDto retryFailedDeliveries(UUID userId, UUID sosId) {
        SosEvent event = sosEventRepository.findByIdAndUserId(sosId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("SOS event not found"));

        List<SosNotificationDelivery> retryable = deliveryRepository.findBySosEventIdAndStatusIn(
                sosId, List.of(SosDeliveryStatus.FAILED, SosDeliveryStatus.DISPATCH_STATUS_UNKNOWN));

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<UserPushToken> activePushTokens = pushTokenRepository.findByUserIdAndActiveTrue(userId);

        for (SosNotificationDelivery delivery : retryable) {
            EmergencyContact contact = delivery.getContactId() != null
                    ? contactRepository.findByIdAndOwnerUserId(delivery.getContactId(), userId).orElse(null)
                    : null;
            if (contact == null) {
                delivery.setRetryCount(delivery.getRetryCount() + 1);
                delivery.setSanitizedErrorCode("CONTACT_NOT_FOUND");
                delivery.setNextRetryAt(null);
                deliveryRepository.save(delivery);
                continue;
            }
            reattemptDelivery(event, contact, delivery, activePushTokens, now);
        }

        List<SosNotificationDelivery> allDeliveries = deliveryRepository.findBySosEventIdOrderByCreatedAtAsc(sosId);
        return toEventDto(event, allDeliveries);
    }

    @Scheduled(fixedDelay = 30000)
    @SchedulerLock(name = "sosRetryJob", lockAtLeastFor = "PT10S", lockAtMostFor = "PT2M")
    @Transactional
    public void processPendingRetries() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<SosNotificationDelivery> due = deliveryRepository
                .findTop50ByStatusInAndNextRetryAtLessThanEqualAndRetryCountLessThanOrderByNextRetryAtAsc(
                        List.of(SosDeliveryStatus.FAILED, SosDeliveryStatus.DISPATCH_STATUS_UNKNOWN),
                        now,
                        MAX_AUTO_RETRIES
                );
        for (SosNotificationDelivery delivery : due) {
            SosEvent event = sosEventRepository.findById(delivery.getSosEventId()).orElse(null);
            if (event == null || event.getStatus() != SosStatus.ACTIVE) {
                delivery.setNextRetryAt(null);
                deliveryRepository.save(delivery);
                continue;
            }
            EmergencyContact contact = delivery.getContactId() != null
                    ? contactRepository.findByIdAndOwnerUserId(delivery.getContactId(), event.getUserId()).orElse(null)
                    : null;
            if (contact == null) {
                delivery.setRetryCount(delivery.getRetryCount() + 1);
                delivery.setSanitizedErrorCode("CONTACT_NOT_FOUND");
                delivery.setNextRetryAt(null);
                deliveryRepository.save(delivery);
                continue;
            }
            List<UserPushToken> activePushTokens = pushTokenRepository.findByUserIdAndActiveTrue(event.getUserId());
            reattemptDelivery(event, contact, delivery, activePushTokens, now);
        }
    }

    @Transactional(readOnly = true)
    public List<SosEventDto> getSosHistory(UUID userId) {
        return sosEventRepository.findByUserIdOrderByActivatedAtDesc(userId)
                .stream()
                .map(e -> toEventDto(e, deliveryRepository.findBySosEventIdOrderByCreatedAtAsc(e.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public SosEventDto getSosDetail(UUID userId, UUID sosId) {
        SosEvent event = sosEventRepository.findByIdAndUserId(sosId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("SOS event not found"));
        List<SosNotificationDelivery> deliveries = deliveryRepository.findBySosEventIdOrderByCreatedAtAsc(sosId);
        return toEventDto(event, deliveries);
    }

    public EmergencyResourcesResponse getIndianEmergencyResources() {
        return new EmergencyResourcesResponse(
                "IN",
                false,
                "SafeRoute does NOT automatically connect to police or 112 emergency dispatch systems. "
                        + "If you are in immediate danger, please place a direct call to 112 or the relevant helpline below.",
                List.of(
                        new IndianEmergencyResourceDto("112", "National Emergency Number (ERSS)",
                                "All-in-one India emergency response for police, fire, and medical assistance.", true),
                        new IndianEmergencyResourceDto("181", "Women's Helpline",
                                "24/7 national helpline for women in distress, domestic violence, and safety support.", true),
                        new IndianEmergencyResourceDto("1091", "Women's Police Helpline",
                                "Dedicated police helpline for women's safety and immediate police assistance.", true),
                        new IndianEmergencyResourceDto("108", "Emergency Ambulance",
                                "24/7 emergency medical and ambulance response service.", true)
                )
        );
    }

    @Transactional
    public UserPushTokenDto registerPushToken(UUID userId, String platform, String token) {
        if (platform == null || platform.isBlank()) {
            throw new IllegalArgumentException("Device platform is required");
        }
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Push token is required");
        }
        String normalizedPlatform = platform.trim().toUpperCase(Locale.ROOT);
        String trimmedToken = token.trim();

        UserPushToken entity = pushTokenRepository.findByUserIdAndToken(userId, trimmedToken)
                .orElseGet(UserPushToken::new);
        entity.setUserId(userId);
        entity.setDevicePlatform(normalizedPlatform);
        entity.setToken(trimmedToken);
        entity.setActive(true);
        entity = pushTokenRepository.save(entity);

        return new UserPushTokenDto(
                entity.getId(),
                entity.getDevicePlatform(),
                maskValue(entity.getToken()),
                entity.isActive(),
                entity.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<NotificationHistoryItemDto> getNotificationHistory(UUID userId) {
        return deliveryRepository.findByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(this::toNotificationHistoryItem)
                .toList();
    }

    @Transactional(readOnly = true)
    public long getUnreadNotificationCount(UUID userId) {
        return deliveryRepository.countByUserIdAndReadAtIsNull(userId);
    }

    @Transactional
    public NotificationHistoryItemDto markNotificationAsRead(UUID userId, UUID notificationId) {
        SosNotificationDelivery delivery = deliveryRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
        if (delivery.getReadAt() == null) {
            delivery.setReadAt(OffsetDateTime.now(ZoneOffset.UTC));
            delivery = deliveryRepository.save(delivery);
        }
        return toNotificationHistoryItem(delivery);
    }

    @Transactional
    public int markAllNotificationsAsRead(UUID userId) {
        return deliveryRepository.markAllAsReadByUserId(userId, OffsetDateTime.now(ZoneOffset.UTC));
    }

    private NotificationHistoryItemDto toNotificationHistoryItem(SosNotificationDelivery d) {
        return new NotificationHistoryItemDto(
                d.getId(),
                d.getSosEventId(),
                d.getContactName(),
                d.getChannel(),
                d.getDestinationMasked(),
                d.getStatus(),
                d.getProviderName(),
                d.getSanitizedErrorCode(),
                d.getRetryCount(),
                d.getConfirmedAt(),
                d.getReadAt(),
                d.getCreatedAt()
        );
    }

    private SosNotificationDelivery dispatchChannel(
            SosEvent event,
            EmergencyContact contact,
            String channel,
            String idempotencyKey,
            List<UserPushToken> activePushTokens,
            OffsetDateTime now) {

        SosNotificationDelivery delivery = new SosNotificationDelivery();
        delivery.setSosEventId(event.getId());
        delivery.setUserId(event.getUserId());
        delivery.setContactId(contact.getId());
        delivery.setContactName(contact.getFullName());
        delivery.setChannel(channel);
        delivery.setIdempotencyKey(idempotencyKey);
        delivery.setRetryCount(0);

        executeProviderDispatch(event, contact, channel, idempotencyKey, activePushTokens, delivery, now);
        delivery = deliveryRepository.save(delivery);
        recordDispatchLog(event.getUserId(), delivery);
        return delivery;
    }

    private void reattemptDelivery(
            SosEvent event,
            EmergencyContact contact,
            SosNotificationDelivery delivery,
            List<UserPushToken> activePushTokens,
            OffsetDateTime now) {
        int nextRetryCount = delivery.getRetryCount() + 1;
        delivery.setRetryCount(nextRetryCount);
        String retryKey = delivery.getIdempotencyKey() + ":r" + nextRetryCount;
        executeProviderDispatch(event, contact, delivery.getChannel(), retryKey, activePushTokens, delivery, now);
        if (delivery.getStatus() == SosDeliveryStatus.FAILED
                || delivery.getStatus() == SosDeliveryStatus.DISPATCH_STATUS_UNKNOWN) {
            delivery.setNextRetryAt(now.plusSeconds(RETRY_BASE_DELAY_SECONDS * nextRetryCount));
        } else {
            delivery.setNextRetryAt(null);
        }
        deliveryRepository.save(delivery);
        recordDispatchLog(event.getUserId(), delivery);
    }

    private void executeProviderDispatch(
            SosEvent event,
            EmergencyContact contact,
            String channel,
            String dispatchKey,
            List<UserPushToken> activePushTokens,
            SosNotificationDelivery delivery,
            OffsetDateTime now) {
        switch (channel) {
            case "SMS" -> {
                String phone = contact.getNormalizedPhoneNumber();
                if (phone == null || phone.isBlank()) {
                    markSkipped(delivery, smsGatewayAdapter.providerName(), "none", "PHONE_MISSING");
                    return;
                }
                delivery.setDestinationMasked(maskValue(phone));
                UUID smsKey = UUID.nameUUIDFromBytes(dispatchKey.getBytes(StandardCharsets.UTF_8));
                SmsGatewayAdapter.SmsSendResult res = smsGatewayAdapter.sendMessage(phone, buildSosText(event), smsKey);
                delivery.setProviderName(res.providerName());
                delivery.setProviderMessageId(res.providerMessageId());
                if (res.outcomeType() == SmsGatewayAdapter.OutcomeType.DEFINITE_ACCEPTANCE) {
                    boolean isMock = isMockSms(res);
                    delivery.setStatus(isMock ? SosDeliveryStatus.MOCK_SENT : SosDeliveryStatus.SENT);
                    delivery.setConfirmedAt(isMock ? null : now);
                    delivery.setSanitizedErrorCode(null);
                    delivery.setNextRetryAt(null);
                } else if (res.outcomeType() == SmsGatewayAdapter.OutcomeType.AMBIGUOUS) {
                    delivery.setStatus(SosDeliveryStatus.DISPATCH_STATUS_UNKNOWN);
                    delivery.setSanitizedErrorCode(sanitizeErrorCode(res.responseCode(), "SMS_AMBIGUOUS"));
                    delivery.setNextRetryAt(now.plusSeconds(RETRY_BASE_DELAY_SECONDS));
                } else {
                    delivery.setStatus(SosDeliveryStatus.FAILED);
                    delivery.setSanitizedErrorCode(sanitizeErrorCode(res.responseCode(), "SMS_FAILED"));
                    delivery.setNextRetryAt(now.plusSeconds(RETRY_BASE_DELAY_SECONDS));
                }
            }
            case "EMAIL" -> {
                String email = contact.getNormalizedEmail();
                if (email == null || email.isBlank()) {
                    markSkipped(delivery, emailDeliveryAdapter.providerName(), "none", "EMAIL_MISSING");
                    return;
                }
                delivery.setDestinationMasked(maskValue(email));
                EmailDeliveryAdapter.EmailSendResult res = emailDeliveryAdapter.sendSosEmail(
                        email,
                        "URGENT: SafeRoute SOS Alert",
                        buildSosText(event),
                        dispatchKey
                );
                delivery.setProviderName(res.providerName());
                delivery.setProviderMessageId(res.providerMessageId());
                delivery.setStatus(res.status());
                delivery.setSanitizedErrorCode(res.sanitizedErrorCode());
                if (res.status() == SosDeliveryStatus.SENT || res.status() == SosDeliveryStatus.DELIVERED) {
                    delivery.setConfirmedAt(now);
                    delivery.setNextRetryAt(null);
                } else if (res.status() == SosDeliveryStatus.FAILED
                        || res.status() == SosDeliveryStatus.DISPATCH_STATUS_UNKNOWN) {
                    delivery.setNextRetryAt(now.plusSeconds(RETRY_BASE_DELAY_SECONDS));
                }
            }
            case "PUSH" -> {
                if (activePushTokens.isEmpty()) {
                    markSkipped(delivery, pushDeliveryAdapter.providerName(), "none", "PUSH_TOKEN_UNAVAILABLE");
                    return;
                }
                UserPushToken token = activePushTokens.get(0);
                delivery.setDestinationMasked(maskValue(token.getToken()));
                PushDeliveryAdapter.PushSendResult res = pushDeliveryAdapter.sendSosPush(
                        token.getToken(),
                        token.getDevicePlatform(),
                        "SafeRoute SOS Alert",
                        buildSosText(event),
                        dispatchKey
                );
                delivery.setProviderName(res.providerName());
                delivery.setProviderMessageId(res.providerMessageId());
                delivery.setStatus(res.status());
                delivery.setSanitizedErrorCode(res.sanitizedErrorCode());
                if (res.status() == SosDeliveryStatus.SENT || res.status() == SosDeliveryStatus.DELIVERED) {
                    delivery.setConfirmedAt(now);
                    delivery.setNextRetryAt(null);
                } else if (res.status() == SosDeliveryStatus.FAILED
                        || res.status() == SosDeliveryStatus.DISPATCH_STATUS_UNKNOWN) {
                    delivery.setNextRetryAt(now.plusSeconds(RETRY_BASE_DELAY_SECONDS));
                }
            }
            default -> markSkipped(delivery, "saferoute-sos", "none", "UNSUPPORTED_CHANNEL");
        }
    }

    private void markSkipped(SosNotificationDelivery delivery, String providerName, String maskedDest, String errorCode) {
        delivery.setProviderName(providerName);
        delivery.setDestinationMasked(maskedDest);
        delivery.setStatus(SosDeliveryStatus.SKIPPED_CHANNEL_UNAVAILABLE);
        delivery.setSanitizedErrorCode(errorCode);
        delivery.setNextRetryAt(null);
    }

    private void recordDispatchLog(UUID userId, SosNotificationDelivery delivery) {
        NotificationDispatchLog entry = new NotificationDispatchLog();
        entry.setUserId(userId);
        entry.setEventType("SOS_ALERT");
        entry.setChannel(delivery.getChannel());
        entry.setDestinationMasked(delivery.getDestinationMasked());
        entry.setStatus(mapToDispatchLogStatus(delivery.getStatus()));
        entry.setProviderName(delivery.getProviderName());
        entry.setSanitizedErrorCode(delivery.getSanitizedErrorCode());
        dispatchLogRepository.save(entry);
    }

    private NotificationDispatchStatus mapToDispatchLogStatus(SosDeliveryStatus status) {
        return switch (status) {
            case QUEUED -> NotificationDispatchStatus.QUEUED;
            case MOCK_SENT -> NotificationDispatchStatus.MOCK_SENT;
            case SENT, DELIVERED -> NotificationDispatchStatus.SENT;
            case FAILED, DISPATCH_STATUS_UNKNOWN -> NotificationDispatchStatus.FAILED;
            case SKIPPED_CHANNEL_UNAVAILABLE -> NotificationDispatchStatus.SKIPPED_CHANNEL_UNAVAILABLE;
        };
    }

    private boolean isMockSms(SmsGatewayAdapter.SmsSendResult res) {
        if (res.providerName() != null && res.providerName().toLowerCase(Locale.ROOT).contains("mock")) {
            return true;
        }
        return "MOCK_ACCEPTED".equalsIgnoreCase(res.responseCode());
    }

    private String sanitizeErrorCode(String code, String fallback) {
        if (code == null || code.isBlank()) {
            return fallback;
        }
        return code.length() > 128 ? code.substring(0, 128) : code;
    }

    private List<String> resolveChannels(NotificationChannel preferred) {
        if (preferred == null || preferred == NotificationChannel.SMS) {
            return List.of("SMS");
        }
        return switch (preferred) {
            case EMAIL -> List.of("EMAIL");
            case PUSH -> List.of("PUSH");
            case ALL -> List.of("SMS", "EMAIL", "PUSH");
            case SMS -> List.of("SMS");
        };
    }

    private String buildIdempotencyKey(UUID sosEventId, UUID contactId, String channel) {
        return sosEventId + ":" + contactId + ":" + channel;
    }

    private String buildSosText(SosEvent event) {
        StringBuilder sb = new StringBuilder("Emergency SOS alert triggered");
        if (event.getLatitude() != null && event.getLongitude() != null) {
            sb.append(" at coordinates ").append(event.getLatitude()).append(",").append(event.getLongitude());
        } else {
            sb.append(" (GPS coordinates unavailable)");
        }
        if (event.getNote() != null && !event.getNote().isBlank()) {
            sb.append(". Note: ").append(event.getNote());
        }
        return sb.toString();
    }

    private void validateCoordinates(Double latitude, Double longitude, Double accuracyMeters) {
        if ((latitude == null) != (longitude == null)) {
            throw new IllegalArgumentException("Both latitude and longitude must be provided together");
        }
        if (latitude != null && (Double.isNaN(latitude) || latitude < -90.0 || latitude > 90.0)) {
            throw new IllegalArgumentException("Latitude must be between -90 and 90");
        }
        if (longitude != null && (Double.isNaN(longitude) || longitude < -180.0 || longitude > 180.0)) {
            throw new IllegalArgumentException("Longitude must be between -180 and 180");
        }
        if (accuracyMeters != null && (Double.isNaN(accuracyMeters) || accuracyMeters < 0.0)) {
            throw new IllegalArgumentException("Accuracy meters must be non-negative");
        }
    }

    private String maskValue(String raw) {
        if (raw == null || raw.isBlank()) {
            return "none";
        }
        int atIdx = raw.indexOf('@');
        if (atIdx > 1) {
            return raw.charAt(0) + "***" + raw.substring(atIdx);
        }
        if (raw.length() <= 4) {
            return "****";
        }
        return "***" + raw.substring(raw.length() - 4);
    }

    private SosEventDto toEventDto(SosEvent event, List<SosNotificationDelivery> deliveries) {
        List<SosDeliveryDto> deliveryDtos = deliveries.stream()
                .map(d -> new SosDeliveryDto(
                        d.getId(),
                        d.getContactId(),
                        d.getContactName(),
                        d.getChannel(),
                        d.getDestinationMasked(),
                        d.getStatus(),
                        d.getRetryCount(),
                        d.getNextRetryAt(),
                        d.getProviderName(),
                        d.getProviderMessageId(),
                        d.getSanitizedErrorCode(),
                        d.getConfirmedAt(),
                        d.getCreatedAt()
                ))
                .toList();
        return new SosEventDto(
                event.getId(),
                event.getUserId(),
                event.getJourneyId(),
                event.getStatus(),
                event.getTriggerSource(),
                event.getLatitude(),
                event.getLongitude(),
                event.getAccuracyMeters(),
                event.getNote(),
                event.getCancelReason(),
                event.getEvidenceHoldId(),
                event.getActivatedAt(),
                event.getCancelledAt(),
                event.getResolvedAt(),
                deliveryDtos
        );
    }
}
