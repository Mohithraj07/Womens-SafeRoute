package com.saferoute.auth.service;

import com.saferoute.users.entity.Role;
import com.saferoute.users.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Service
public class JwtService {

    private final SecretKey signingKey;
    private final String issuer;
    private final long accessExpirationSeconds;
    private final String recipientAudience;

    public JwtService(
            @Value("${saferoute.jwt.secret:dev-only-jwt-secret-key-minimum-32-bytes-long!}") String secret,
            @Value("${saferoute.jwt.issuer:womens-saferoute}") String issuer,
            @Value("${saferoute.jwt.access-expiration-seconds:900}") long accessExpirationSeconds,
            @Value("${saferoute.recipient.jwt-audience:saferoute-recipient}") String recipientAudience) {
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            throw new IllegalStateException("JWT secret must be at least 32 bytes");
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
        this.issuer = issuer;
        this.accessExpirationSeconds = accessExpirationSeconds;
        this.recipientAudience = recipientAudience;
    }

    public String generateAccessToken(User user) {
        return generateAccessToken(user, null);
    }

    public String generateAccessToken(User user, UUID sessionId) {
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(accessExpirationSeconds);
        List<String> roles = user.getRoles().stream()
                .map(Role::getName)
                .sorted()
                .toList();

        var builder = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(issuer)
                .subject(user.getId().toString())
                .claim("email", user.getNormalizedEmail())
                .claim("roles", roles);

        if (sessionId != null) {
            builder.claim("sid", sessionId.toString());
        }

        return builder
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(signingKey)
                .compact();
    }

    public Claims parseAndValidate(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(issuer)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public String generateRecipientAccessToken(
            UUID contactId,
            UUID recipientSessionId,
            UUID shareId,
            UUID journeyId,
            long authVersion,
            Instant expiresAt) {
        Instant now = Instant.now();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(issuer)
                .subject(contactId.toString())
                .audience().add(recipientAudience).and()
                .claim("rsid", recipientSessionId.toString())
                .claim("shareId", shareId.toString())
                .claim("journeyId", journeyId.toString())
                .claim("authVersion", authVersion)
                .claim("scope", List.of("LOCATION_READ"))
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey)
                .compact();
    }

    public Claims parseAndValidateRecipientToken(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(issuer)
                .requireAudience(recipientAudience)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public String getRecipientAudience() {
        return recipientAudience;
    }

    public long getAccessExpirationSeconds() {
        return accessExpirationSeconds;
    }
}
