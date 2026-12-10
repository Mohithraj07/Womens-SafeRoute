package com.saferoute.auth.service;

import com.saferoute.contacts.entity.EmergencyContact;
import com.saferoute.contacts.repository.EmergencyContactRepository;
import com.saferoute.location.entity.LocationShare;
import com.saferoute.location.entity.RecipientAccessSession;
import com.saferoute.location.repository.LocationShareRepository;
import com.saferoute.location.repository.RecipientAccessSessionRepository;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Component
public class RecipientJwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final RecipientAccessSessionRepository sessionRepository;
    private final LocationShareRepository shareRepository;
    private final EmergencyContactRepository contactRepository;

    public RecipientJwtAuthenticationFilter(
            JwtService jwtService,
            RecipientAccessSessionRepository sessionRepository,
            LocationShareRepository shareRepository,
            EmergencyContactRepository contactRepository) {
        this.jwtService = jwtService;
        this.sessionRepository = sessionRepository;
        this.shareRepository = shareRepository;
        this.contactRepository = contactRepository;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri == null || !uri.startsWith("/api/v1/recipient/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }
        String token = header.substring(7).trim();
        if (token.isEmpty()) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            Claims claims = jwtService.parseAndValidateRecipientToken(token);
            UUID contactId = UUID.fromString(claims.getSubject());
            UUID rsid = UUID.fromString(claims.get("rsid", String.class));
            UUID shareId = UUID.fromString(claims.get("shareId", String.class));
            UUID journeyId = UUID.fromString(claims.get("journeyId", String.class));
            Number authVersionNum = claims.get("authVersion", Number.class);
            if (authVersionNum == null) {
                throw new IllegalArgumentException("Missing authVersion");
            }
            long authVersion = authVersionNum.longValue();
            OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

            RecipientAccessSession session = sessionRepository
                    .findByIdAndRevocationState(rsid, LocationShare.RevocationState.ACTIVE)
                    .orElse(null);
            LocationShare share = shareRepository.findById(shareId).orElse(null);
            EmergencyContact contact = contactRepository.findById(contactId).orElse(null);

            if (session != null && share != null && contact != null
                    && session.getShareId().equals(shareId)
                    && session.getContactId().equals(contactId)
                    && share.getJourneyId().equals(journeyId)
                    && share.getRevocationState() == LocationShare.RevocationState.ACTIVE
                    && session.getExpiresAt().isAfter(now)
                    && share.getExpiresAt().isAfter(now)
                    && share.getAuthVersion() == authVersion
                    && contact.isLiveLocationSharingEligible()) {
                RecipientPrincipal principal = new RecipientPrincipal(
                        contactId, rsid, shareId, journeyId, authVersion);
                UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                        principal, null, List.of(new SimpleGrantedAuthority("ROLE_RECIPIENT")));
                SecurityContextHolder.getContext().setAuthentication(auth);
            } else {
                SecurityContextHolder.clearContext();
            }
        } catch (Exception ex) {
            SecurityContextHolder.clearContext();
        }

        filterChain.doFilter(request, response);
    }
}
