package com.saferoute.sos;

import com.saferoute.common.exception.GlobalExceptionHandler;
import com.saferoute.common.exception.ResourceNotFoundException;
import com.saferoute.contacts.entity.AvailabilityStatus;
import com.saferoute.contacts.entity.EmergencyContact;
import com.saferoute.contacts.entity.NotificationChannel;
import com.saferoute.contacts.repository.EmergencyContactRepository;
import com.saferoute.incidents.entity.IncidentEvidenceHold;
import com.saferoute.incidents.repository.IncidentEvidenceHoldRepository;
import com.saferoute.journeys.entity.Journey;
import com.saferoute.journeys.repository.JourneyRepository;
import com.saferoute.notifications.entity.NotificationDispatchLog;
import com.saferoute.notifications.entity.NotificationDispatchStatus;
import com.saferoute.notifications.repository.NotificationDispatchLogRepository;
import com.saferoute.notifications.service.DevMockSmsGatewayAdapter;
import com.saferoute.notifications.service.SmsGatewayAdapter;
import com.saferoute.sos.controller.SosController;
import com.saferoute.sos.dto.ActivateSosRequest;
import com.saferoute.sos.dto.EmergencyResourcesResponse;
import com.saferoute.sos.dto.SosEventDto;
import com.saferoute.sos.entity.SosDeliveryStatus;
import com.saferoute.sos.entity.SosEvent;
import com.saferoute.sos.entity.SosNotificationDelivery;
import com.saferoute.sos.entity.SosStatus;
import com.saferoute.sos.entity.UserPushToken;
import com.saferoute.sos.repository.SosEventRepository;
import com.saferoute.sos.repository.SosNotificationDeliveryRepository;
import com.saferoute.sos.repository.UserPushTokenRepository;
import com.saferoute.sos.service.DevMockEmailDeliveryAdapter;
import com.saferoute.sos.service.DevMockPushDeliveryAdapter;
import com.saferoute.sos.service.EmailDeliveryAdapter;
import com.saferoute.sos.service.PushDeliveryAdapter;
import com.saferoute.sos.service.SosService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class SosServiceAndControllerTest {

    @Mock
    private SosEventRepository sosEventRepository;
    @Mock
    private SosNotificationDeliveryRepository deliveryRepository;
    @Mock
    private UserPushTokenRepository pushTokenRepository;
    @Mock
    private EmergencyContactRepository contactRepository;
    @Mock
    private JourneyRepository journeyRepository;
    @Mock
    private IncidentEvidenceHoldRepository evidenceHoldRepository;
    @Mock
    private NotificationDispatchLogRepository dispatchLogRepository;

    private SosService sosService;
    private UUID userId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        sosService = new SosService(
                sosEventRepository,
                deliveryRepository,
                pushTokenRepository,
                contactRepository,
                journeyRepository,
                evidenceHoldRepository,
                dispatchLogRepository,
                new DevMockSmsGatewayAdapter(),
                new DevMockEmailDeliveryAdapter(),
                new DevMockPushDeliveryAdapter()
        );
    }

    @Test
    void activateSosCreatesEvidenceHoldAndNotifiesDndContactsWithMockSent() {
        UUID journeyId = UUID.randomUUID();
        Journey journey = new Journey();
        journey.setId(journeyId);
        journey.setOwnerUserId(userId);
        when(journeyRepository.findByIdAndOwnerUserId(journeyId, userId)).thenReturn(Optional.of(journey));

        when(sosEventRepository.save(any(SosEvent.class))).thenAnswer(inv -> {
            SosEvent e = inv.getArgument(0);
            if (e.getId() == null) {
                e.setId(UUID.randomUUID());
            }
            return e;
        });
        when(evidenceHoldRepository.save(any(IncidentEvidenceHold.class))).thenAnswer(inv -> {
            IncidentEvidenceHold h = inv.getArgument(0);
            h.setId(UUID.randomUUID());
            return h;
        });
        when(deliveryRepository.save(any(SosNotificationDelivery.class))).thenAnswer(inv -> {
            SosNotificationDelivery d = inv.getArgument(0);
            if (d.getId() == null) {
                d.setId(UUID.randomUUID());
            }
            return d;
        });

        EmergencyContact dndContact = new EmergencyContact();
        dndContact.setId(UUID.randomUUID());
        dndContact.setOwnerUserId(userId);
        dndContact.setFullName("Mom DND");
        dndContact.setNormalizedPhoneNumber("+919876543210");
        dndContact.setNormalizedEmail("mom@example.com");
        dndContact.setAvailabilityStatus(AvailabilityStatus.DO_NOT_DISTURB);
        dndContact.setNotifyOnSos(true);
        dndContact.setActive(true);
        dndContact.setPreferredChannel(NotificationChannel.ALL);

        UserPushToken pushToken = new UserPushToken();
        pushToken.setId(UUID.randomUUID());
        pushToken.setUserId(userId);
        pushToken.setDevicePlatform("ANDROID");
        pushToken.setToken("fcm-token-12345678");
        pushToken.setActive(true);

        when(contactRepository.findAllByOwnerUserIdOrderByActiveDescPriorityOrderAscCreatedAtAsc(userId))
                .thenReturn(List.of(dndContact));
        when(pushTokenRepository.findByUserIdAndActiveTrue(userId)).thenReturn(List.of(pushToken));

        SosEventDto result = sosService.activateSos(userId, new ActivateSosRequest(
                journeyId, "SHAKE_GESTURE", 12.9716, 77.5946, 8.0, "Need help"));

        assertEquals(SosStatus.ACTIVE, result.status());
        assertNotNull(result.evidenceHoldId());
        assertEquals(3, result.deliveries().size());
        assertTrue(result.deliveries().stream().allMatch(d -> d.status() == SosDeliveryStatus.MOCK_SENT));
        assertTrue(result.deliveries().stream().allMatch(d -> d.confirmedAt() == null));

        ArgumentCaptor<IncidentEvidenceHold> holdCaptor = ArgumentCaptor.forClass(IncidentEvidenceHold.class);
        verify(evidenceHoldRepository).save(holdCaptor.capture());
        assertEquals("SOS", holdCaptor.getValue().getHoldType());
        assertTrue(holdCaptor.getValue().isActive());
        assertTrue(holdCaptor.getValue().getRetainUntil().isAfter(OffsetDateTime.now(ZoneOffset.UTC).plusDays(89)));

        verify(dispatchLogRepository, times(3)).save(any(NotificationDispatchLog.class));
    }

    @Test
    void duplicateIdempotencyKeyPreventsDuplicateDelivery() {
        when(sosEventRepository.save(any(SosEvent.class))).thenAnswer(inv -> {
            SosEvent e = inv.getArgument(0);
            if (e.getId() == null) {
                e.setId(UUID.randomUUID());
            }
            return e;
        });

        EmergencyContact contact = new EmergencyContact();
        contact.setId(UUID.randomUUID());
        contact.setOwnerUserId(userId);
        contact.setFullName("Sister");
        contact.setNormalizedPhoneNumber("+919811112222");
        contact.setNotifyOnSos(true);
        contact.setActive(true);
        contact.setPreferredChannel(NotificationChannel.SMS);

        when(contactRepository.findAllByOwnerUserIdOrderByActiveDescPriorityOrderAscCreatedAtAsc(userId))
                .thenReturn(List.of(contact));
        when(deliveryRepository.existsByIdempotencyKey(anyString())).thenReturn(true);

        SosEventDto result = sosService.activateSos(userId, new ActivateSosRequest(
                null, "MANUAL_BUTTON", null, null, null, null));

        assertTrue(result.deliveries().isEmpty());
        verify(deliveryRepository, never()).save(any());
        verify(dispatchLogRepository, never()).save(any());
    }

    @Test
    void providerFailureRecordedAsFailedAndSupportsRetry() {
        SmsGatewayAdapter failingSms = mock(SmsGatewayAdapter.class);
        EmailDeliveryAdapter emailAdapter = new DevMockEmailDeliveryAdapter();
        PushDeliveryAdapter pushAdapter = new DevMockPushDeliveryAdapter();

        SosService serviceWithCustomSms = new SosService(
                sosEventRepository, deliveryRepository, pushTokenRepository,
                contactRepository, journeyRepository, evidenceHoldRepository,
                dispatchLogRepository, failingSms, emailAdapter, pushAdapter);

        when(sosEventRepository.save(any(SosEvent.class))).thenAnswer(inv -> {
            SosEvent e = inv.getArgument(0);
            if (e.getId() == null) {
                e.setId(UUID.randomUUID());
            }
            return e;
        });
        when(deliveryRepository.save(any(SosNotificationDelivery.class))).thenAnswer(inv -> {
            SosNotificationDelivery d = inv.getArgument(0);
            if (d.getId() == null) {
                d.setId(UUID.randomUUID());
            }
            return d;
        });

        EmergencyContact contact = new EmergencyContact();
        contact.setId(UUID.randomUUID());
        contact.setOwnerUserId(userId);
        contact.setFullName("Friend");
        contact.setNormalizedPhoneNumber("+919822223333");
        contact.setNotifyOnSos(true);
        contact.setActive(true);
        contact.setPreferredChannel(NotificationChannel.SMS);

        when(contactRepository.findAllByOwnerUserIdOrderByActiveDescPriorityOrderAscCreatedAtAsc(userId))
                .thenReturn(List.of(contact));
        when(failingSms.sendMessage(anyString(), anyString(), any(UUID.class)))
                .thenReturn(new SmsGatewayAdapter.SmsSendResult(
                        SmsGatewayAdapter.OutcomeType.DEFINITE_NON_ACCEPTANCE,
                        SmsGatewayAdapter.TransportStage.PROVIDER_RESPONDED,
                        "http-sms", null, 502, "GATEWAY_502"));

        SosEventDto activated = serviceWithCustomSms.activateSos(userId, new ActivateSosRequest(
                null, "MANUAL_BUTTON", 12.9, 77.5, 10.0, null));

        assertEquals(1, activated.deliveries().size());
        assertEquals(SosDeliveryStatus.FAILED, activated.deliveries().get(0).status());
        assertNull(activated.deliveries().get(0).confirmedAt());
        assertNotNull(activated.deliveries().get(0).nextRetryAt());

        // Now prepare retry where provider succeeds
        SosEvent savedEvent = new SosEvent();
        savedEvent.setId(activated.id());
        savedEvent.setUserId(userId);
        savedEvent.setStatus(SosStatus.ACTIVE);
        savedEvent.setTriggerSource("MANUAL_BUTTON");
        savedEvent.setActivatedAt(activated.activatedAt());

        SosNotificationDelivery failedDelivery = new SosNotificationDelivery();
        failedDelivery.setId(activated.deliveries().get(0).id());
        failedDelivery.setSosEventId(activated.id());
        failedDelivery.setUserId(userId);
        failedDelivery.setContactId(contact.getId());
        failedDelivery.setContactName(contact.getFullName());
        failedDelivery.setChannel("SMS");
        failedDelivery.setDestinationMasked("***3333");
        failedDelivery.setIdempotencyKey(activated.id() + ":" + contact.getId() + ":SMS");
        failedDelivery.setStatus(SosDeliveryStatus.FAILED);
        failedDelivery.setRetryCount(0);
        failedDelivery.setProviderName("http-sms");

        when(sosEventRepository.findByIdAndUserId(activated.id(), userId)).thenReturn(Optional.of(savedEvent));
        when(deliveryRepository.findBySosEventIdAndStatusIn(
                activated.id(), List.of(SosDeliveryStatus.FAILED, SosDeliveryStatus.DISPATCH_STATUS_UNKNOWN)))
                .thenReturn(List.of(failedDelivery));
        when(contactRepository.findByIdAndOwnerUserId(contact.getId(), userId)).thenReturn(Optional.of(contact));
        when(failingSms.sendMessage(anyString(), anyString(), any(UUID.class)))
                .thenReturn(new SmsGatewayAdapter.SmsSendResult(
                        SmsGatewayAdapter.OutcomeType.DEFINITE_ACCEPTANCE,
                        SmsGatewayAdapter.TransportStage.PROVIDER_RESPONDED,
                        "http-sms", "provider-msg-99", 200, "OK"));
        when(deliveryRepository.findBySosEventIdOrderByCreatedAtAsc(activated.id()))
                .thenReturn(List.of(failedDelivery));

        SosEventDto retried = serviceWithCustomSms.retryFailedDeliveries(userId, activated.id());
        assertEquals(1, retried.deliveries().get(0).retryCount());
        assertEquals(SosDeliveryStatus.SENT, retried.deliveries().get(0).status());
        assertEquals("provider-msg-99", retried.deliveries().get(0).providerMessageId());
        assertNotNull(retried.deliveries().get(0).confirmedAt());
        assertNull(retried.deliveries().get(0).nextRetryAt());

        ArgumentCaptor<NotificationDispatchLog> logCaptor = ArgumentCaptor.forClass(NotificationDispatchLog.class);
        verify(dispatchLogRepository, times(2)).save(logCaptor.capture());
        assertEquals(NotificationDispatchStatus.FAILED, logCaptor.getAllValues().get(0).getStatus());
        assertEquals(NotificationDispatchStatus.SENT, logCaptor.getAllValues().get(1).getStatus());
    }

    @Test
    void cancellationAndIdorProtectionEnforcedAcrossServiceAndController() throws Exception {
        UUID sosId = UUID.randomUUID();
        UUID attackerId = UUID.randomUUID();

        SosEvent event = new SosEvent();
        event.setId(sosId);
        event.setUserId(userId);
        event.setStatus(SosStatus.ACTIVE);
        event.setTriggerSource("MANUAL_BUTTON");
        event.setActivatedAt(OffsetDateTime.now(ZoneOffset.UTC));

        when(sosEventRepository.findByIdAndUserId(sosId, attackerId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> sosService.getSosDetail(attackerId, sosId));
        assertThrows(ResourceNotFoundException.class, () -> sosService.cancelSos(attackerId, sosId, "attacker"));

        when(sosEventRepository.findByIdAndUserId(sosId, userId)).thenReturn(Optional.of(event));
        when(sosEventRepository.save(any(SosEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        when(deliveryRepository.findBySosEventIdOrderByCreatedAtAsc(sosId)).thenReturn(List.of());

        SosEventDto cancelled = sosService.cancelSos(userId, sosId, "False alarm");
        assertEquals(SosStatus.CANCELLED, cancelled.status());
        assertEquals("False alarm", cancelled.cancelReason());
        assertNotNull(cancelled.cancelledAt());

        // Verify controller endpoint enforces 404 for attacker via MockMvc
        SosController controller = new SosController(sosService);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new HandlerMethodArgumentResolver() {
                    @Override
                    public boolean supportsParameter(MethodParameter parameter) {
                        return parameter.hasParameterAnnotation(AuthenticationPrincipal.class);
                    }

                    @Override
                    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                                  NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
                        return attackerId;
                    }
                })
                .build();

        mockMvc.perform(get("/api/v1/sos/{sosId}", sosId))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/sos/{sosId}/cancel", sosId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"hijack\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/sos/emergency-resources"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.country").value("IN"))
                .andExpect(jsonPath("$.data.autoDispatchSupported").value(false))
                .andExpect(jsonPath("$.data.resources[0].number").value("112"));
    }

    @Test
    void indianEmergencyResourcesInclude112AndExplicitDisclaimer() {
        EmergencyResourcesResponse response = sosService.getIndianEmergencyResources();
        assertEquals("IN", response.country());
        assertFalse(response.autoDispatchSupported());
        assertTrue(response.disclaimer().contains("does NOT automatically connect to police or 112"));
        assertTrue(response.resources().stream().anyMatch(r -> "112".equals(r.number())));
        assertTrue(response.resources().stream().anyMatch(r -> "181".equals(r.number())));
        assertTrue(response.resources().stream().anyMatch(r -> "1091".equals(r.number())));
        assertTrue(response.resources().stream().anyMatch(r -> "108".equals(r.number())));
    }

    @Test
    void notificationUnreadCountAndMarkReadRespectUserOwnership() {
        UUID notifId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        SosNotificationDelivery delivery = new SosNotificationDelivery();
        delivery.setId(notifId);
        delivery.setSosEventId(UUID.randomUUID());
        delivery.setUserId(userId);
        delivery.setContactName("Mother");
        delivery.setChannel("SMS");
        delivery.setDestinationMasked("+91******9999");
        delivery.setStatus(SosDeliveryStatus.MOCK_SENT);
        delivery.setProviderName("dev-mock-sms");

        when(deliveryRepository.countByUserIdAndReadAtIsNull(userId)).thenReturn(1L);
        when(deliveryRepository.findByIdAndUserId(notifId, userId)).thenReturn(Optional.of(delivery));
        when(deliveryRepository.findByIdAndUserId(notifId, otherUserId)).thenReturn(Optional.empty());
        when(deliveryRepository.save(any(SosNotificationDelivery.class))).thenAnswer(inv -> inv.getArgument(0));
        when(deliveryRepository.markAllAsReadByUserId(eq(userId), any())).thenReturn(1);

        assertEquals(1L, sosService.getUnreadNotificationCount(userId));
        var updated = sosService.markNotificationAsRead(userId, notifId);
        assertNotNull(updated.readAt());
        assertThrows(ResourceNotFoundException.class, () -> sosService.markNotificationAsRead(otherUserId, notifId));
        assertEquals(1, sosService.markAllNotificationsAsRead(userId));
    }
}
