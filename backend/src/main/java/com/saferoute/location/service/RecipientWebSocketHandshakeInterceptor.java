package com.saferoute.location.service;

import com.saferoute.auth.service.JwtService;
import com.saferoute.auth.service.RecipientPrincipal;
import com.saferoute.contacts.entity.EmergencyContact;
import com.saferoute.contacts.repository.EmergencyContactRepository;
import com.saferoute.location.entity.LocationShare;
import com.saferoute.location.entity.RecipientAccessSession;
import com.saferoute.location.repository.LocationShareRepository;
import com.saferoute.location.repository.RecipientAccessSessionRepository;
import io.jsonwebtoken.Claims;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class RecipientWebSocketHandshakeInterceptor implements HandshakeInterceptor {

    private static final String TICKET_PREFIX = "ticket.";
    public static final String SUBPROTOCOL = "saferoute.v1";

    private final JwtService jwtService;
    private final RecipientAccessSessionRepository sessionRepository;
    private final LocationShareRepository shareRepository;
    private final EmergencyContactRepository contactRepository;
    private final RecipientWsTicketService wsTicketService;

    public RecipientWebSocketHandshakeInterceptor(
            JwtService jwtService,
            RecipientAccessSessionRepository sessionRepository,
            LocationShareRepository shareRepository,
            EmergencyContactRepository contactRepository,
            RecipientWsTicketService wsTicketService) {
        this.jwtService = jwtService;
        this.sessionRepository = sessionRepository;
        this.shareRepository = shareRepository;
        this.contactRepository = contactRepository;
        this.wsTicketService = wsTicketService;
    }

    @Override
    public boolean beforeHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Map<String, Object> attributes) {

        String ticketRaw = extractTicketSubprotocol(request.getHeaders().get("Sec-WebSocket-Protocol"));
        if (ticketRaw != null) {
            RecipientPrincipal principal = wsTicketService.consumeAndValidateTicket(ticketRaw);
            if (principal == null) {
                response.setStatusCode(HttpStatus.FORBIDDEN);
                return false;
            }
            attributes.put("rsid", principal.recipientSessionId());
            attributes.put("shareId", principal.shareId());
            attributes.put("journeyId", principal.journeyId());
            attributes.put("authVersion", principal.authVersion());
            return true;
        }

        String authHeader = request.getHeaders().getFirst("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
        String token = authHeader.substring(7).trim();
        try {
            Claims claims = jwtService.parseAndValidateRecipientToken(token);
            UUID contactId = UUID.fromString(claims.getSubject());
            UUID rsid = UUID.fromString(claims.get("rsid", String.class));
            UUID shareId = UUID.fromString(claims.get("shareId", String.class));
            UUID journeyId = UUID.fromString(claims.get("journeyId", String.class));
            Number authVerNum = claims.get("authVersion", Number.class);
            if (authVerNum == null) {
                response.setStatusCode(HttpStatus.FORBIDDEN);
                return false;
            }
            long authVersion = authVerNum.longValue();
            OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

            RecipientAccessSession session = sessionRepository
                    .findByIdAndRevocationState(rsid, LocationShare.RevocationState.ACTIVE)
                    .orElse(null);
            LocationShare share = shareRepository.findById(shareId).orElse(null);
            EmergencyContact contact = contactRepository.findById(contactId).orElse(null);

            if (session == null || share == null || contact == null
                    || !session.getShareId().equals(shareId)
                    || !session.getContactId().equals(contactId)
                    || !share.getJourneyId().equals(journeyId)
                    || share.getRevocationState() != LocationShare.RevocationState.ACTIVE
                    || !session.getExpiresAt().isAfter(now)
                    || !share.getExpiresAt().isAfter(now)
                    || share.getAuthVersion() != authVersion
                    || !contact.isLiveLocationSharingEligible()) {
                response.setStatusCode(HttpStatus.FORBIDDEN);
                return false;
            }

            attributes.put("rsid", rsid);
            attributes.put("shareId", shareId);
            attributes.put("journeyId", journeyId);
            attributes.put("authVersion", authVersion);
            return true;
        } catch (Exception ex) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
    }

    private String extractTicketSubprotocol(List<String> protocolHeaders) {
        if (protocolHeaders == null) {
            return null;
        }
        for (String header : protocolHeaders) {
            if (header == null) continue;
            for (String part : header.split(",")) {
                String trimmed = part.trim();
                if (trimmed.startsWith(TICKET_PREFIX) && trimmed.length() > TICKET_PREFIX.length()) {
                    return trimmed.substring(TICKET_PREFIX.length());
                }
            }
        }
        return null;
    }

    @Override
    public void afterHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Exception exception) {
    }
}
