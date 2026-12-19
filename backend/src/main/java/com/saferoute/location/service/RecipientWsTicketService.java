package com.saferoute.location.service;

import com.saferoute.auth.service.RecipientPrincipal;
import com.saferoute.contacts.entity.EmergencyContact;
import com.saferoute.contacts.repository.EmergencyContactRepository;
import com.saferoute.location.entity.LocationShare;
import com.saferoute.location.entity.RecipientAccessSession;
import com.saferoute.location.entity.RecipientWsTicket;
import com.saferoute.location.repository.LocationShareRepository;
import com.saferoute.location.repository.RecipientAccessSessionRepository;
import com.saferoute.location.repository.RecipientWsTicketRepository;
import com.saferoute.notifications.service.OtpCryptoService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Service
public class RecipientWsTicketService {

    private final RecipientWsTicketRepository ticketRepository;
    private final RecipientAccessSessionRepository sessionRepository;
    private final LocationShareRepository shareRepository;
    private final EmergencyContactRepository contactRepository;
    private final OtpCryptoService cryptoService;
    private final long ticketTtlSeconds;

    public RecipientWsTicketService(
            RecipientWsTicketRepository ticketRepository,
            RecipientAccessSessionRepository sessionRepository,
            LocationShareRepository shareRepository,
            EmergencyContactRepository contactRepository,
            OtpCryptoService cryptoService,
            @Value("${saferoute.recipient.ws-ticket-ttl-seconds:60}") long ticketTtlSeconds) {
        this.ticketRepository = ticketRepository;
        this.sessionRepository = sessionRepository;
        this.shareRepository = shareRepository;
        this.contactRepository = contactRepository;
        this.cryptoService = cryptoService;
        this.ticketTtlSeconds = Math.max(15L, ticketTtlSeconds);
    }

    public record IssuedTicket(String ticket, OffsetDateTime expiresAt) {}

    @Transactional
    public IssuedTicket issueTicket(RecipientPrincipal principal) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime expiresAt = now.plusSeconds(ticketTtlSeconds);
        String rawTicket = cryptoService.generateHighEntropyToken();

        RecipientWsTicket entity = new RecipientWsTicket();
        entity.setTicketHmac(cryptoService.hmacSha256("ws-ticket:" + rawTicket));
        entity.setRecipientSessionId(principal.recipientSessionId());
        entity.setShareId(principal.shareId());
        entity.setJourneyId(principal.journeyId());
        entity.setContactId(principal.contactId());
        entity.setAuthVersion(principal.authVersion());
        entity.setExpiresAt(expiresAt);
        ticketRepository.save(entity);

        return new IssuedTicket(rawTicket, expiresAt);
    }

    /**
     * Atomically consumes a single-use WebSocket ticket and verifies session, share, and contact eligibility.
     */
    @Transactional
    public RecipientPrincipal consumeAndValidateTicket(String rawTicket) {
        if (rawTicket == null || rawTicket.isBlank()) {
            return null;
        }
        String hmac = cryptoService.hmacSha256("ws-ticket:" + rawTicket.trim());
        RecipientWsTicket ticket = ticketRepository.findByTicketHmacForUpdate(hmac).orElse(null);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        if (ticket == null
                || ticket.getConsumedAt() != null
                || ticket.getRevokedAt() != null
                || !ticket.getExpiresAt().isAfter(now)) {
            return null;
        }

        // Single-use consumption
        ticket.setConsumedAt(now);
        ticketRepository.save(ticket);

        RecipientAccessSession session = sessionRepository
                .findByIdAndRevocationState(ticket.getRecipientSessionId(), LocationShare.RevocationState.ACTIVE)
                .orElse(null);
        LocationShare share = shareRepository.findById(ticket.getShareId()).orElse(null);
        EmergencyContact contact = contactRepository.findById(ticket.getContactId()).orElse(null);

        if (session == null || share == null || contact == null
                || !session.getShareId().equals(ticket.getShareId())
                || !session.getContactId().equals(ticket.getContactId())
                || !share.getJourneyId().equals(ticket.getJourneyId())
                || share.getRevocationState() != LocationShare.RevocationState.ACTIVE
                || !session.getExpiresAt().isAfter(now)
                || !share.getExpiresAt().isAfter(now)
                || share.getAuthVersion() != ticket.getAuthVersion()
                || !contact.isLiveLocationSharingEligible()) {
            return null;
        }

        return new RecipientPrincipal(
                ticket.getContactId(),
                ticket.getRecipientSessionId(),
                ticket.getShareId(),
                ticket.getJourneyId(),
                ticket.getAuthVersion()
        );
    }
}
