package com.saferoute.location.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.location.entity.LocationShare;
import com.saferoute.location.repository.LocationShareRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.SubProtocolCapable;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Component
public class RecipientWebSocketHandler extends TextWebSocketHandler implements SubProtocolCapable {

    private final RecipientWebSocketRegistry registry;
    private final LocationShareRepository shareRepository;
    private final ObjectMapper objectMapper;

    public RecipientWebSocketHandler(
            RecipientWebSocketRegistry registry,
            LocationShareRepository shareRepository,
            ObjectMapper objectMapper) {
        this.registry = registry;
        this.shareRepository = shareRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    public List<String> getSubProtocols() {
        return List.of(RecipientWebSocketHandshakeInterceptor.SUBPROTOCOL);
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        UUID rsid = (UUID) session.getAttributes().get("rsid");
        UUID shareId = (UUID) session.getAttributes().get("shareId");
        UUID journeyId = (UUID) session.getAttributes().get("journeyId");
        Long authVersion = (Long) session.getAttributes().get("authVersion");
        if (rsid == null || shareId == null || journeyId == null || authVersion == null) {
            try {
                session.close(CloseStatus.POLICY_VIOLATION);
            } catch (Exception ignored) {}
            return;
        }

        TrackedRecipientSession.TransportAdapter adapter = new SpringSessionTransportAdapter(session);
        TrackedRecipientSession tracked = new TrackedRecipientSession(rsid, shareId, journeyId, authVersion, adapter);
        registry.register(tracked);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        UUID rsid = (UUID) session.getAttributes().get("rsid");
        if (rsid != null) {
            TrackedRecipientSession tracked = registry.getByRsid(rsid);
            if (tracked != null) {
                tracked.initiateShutdown(false);
                registry.remove(rsid);
                tracked.markClosedAfterRegistryRemoval();
            }
        }
    }

    public void broadcastLocationToAuthorizedRecipients(UUID journeyId, double lat, double lng, double accuracyMeters, OffsetDateTime recordedAt) {
        List<LocationShare> activeShares = shareRepository.findByJourneyIdAndRevocationState(
                journeyId, LocationShare.RevocationState.ACTIVE);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        for (LocationShare share : activeShares) {
            if (!share.getExpiresAt().isAfter(now)) {
                continue;
            }
            List<TrackedRecipientSession> sessions = registry.getByShareId(share.getId());
            if (sessions.isEmpty()) {
                continue;
            }
            String envelope;
            try {
                envelope = objectMapper.writeValueAsString(Map.of(
                        "type", "LOCATION_UPDATE",
                        "journeyId", journeyId.toString(),
                        "shareId", share.getId().toString(),
                        "authEpoch", share.getAuthVersion(),
                        "timestamp", recordedAt.toString(),
                        "payload", Map.of(
                                "latitude", lat,
                                "longitude", lng,
                                "accuracyMeters", accuracyMeters
                        )
                ));
            } catch (Exception ex) {
                continue;
            }

            for (TrackedRecipientSession s : sessions) {
                boolean sent = s.trySubmitAndForward(share.getAuthVersion(), envelope, () -> {
                    LocationShare latest = shareRepository.findById(share.getId()).orElse(null);
                    if (latest == null || latest.getRevocationState() != LocationShare.RevocationState.ACTIVE
                            || !latest.getExpiresAt().isAfter(OffsetDateTime.now(ZoneOffset.UTC))) {
                        throw new IllegalStateException("Share no longer active");
                    }
                    return latest.getAuthVersion();
                });
                if (!sent && s.getState() != TrackedRecipientSession.LifecycleState.OPEN) {
                    registry.remove(s.getRecipientSessionId());
                    s.markClosedAfterRegistryRemoval();
                }
            }
        }
    }

    private static class SpringSessionTransportAdapter implements TrackedRecipientSession.TransportAdapter {
        private final WebSocketSession session;
        private volatile boolean terminated = false;

        SpringSessionTransportAdapter(WebSocketSession session) {
            this.session = session;
        }

        @Override
        public CompletableFuture<Void> sendAsync(String payload) {
            return CompletableFuture.runAsync(() -> {
                try {
                    if (session.isOpen()) {
                        session.sendMessage(new TextMessage(payload));
                    }
                } catch (Exception ex) {
                    throw new RuntimeException(ex);
                }
            });
        }

        @Override
        public boolean closeWebSocketGracefully() {
            try {
                if (session.isOpen()) {
                    session.close(new CloseStatus(4403, "Access revoked"));
                }
                terminated = !session.isOpen();
                return true;
            } catch (Exception ex) {
                return false;
            }
        }

        @Override
        public boolean forceTerminateUnderlyingTransport() {
            try {
                if (session.isOpen()) {
                    session.close(CloseStatus.GOING_AWAY);
                }
                terminated = !session.isOpen();
                return terminated;
            } catch (Exception ex) {
                return false;
            }
        }

        @Override
        public boolean isUnderlyingTransportTerminated() {
            return terminated || !session.isOpen();
        }

        @Override
        public boolean cancellationGuaranteesNoEmission() {
            return false;
        }
    }
}
