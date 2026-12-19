package com.saferoute.auth.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

@Service
public class TokenHashService {

    private static final String HMAC_SHA256 = "HmacSHA256";
    private final byte[] pepperBytes;

    public TokenHashService(
            @Value("${saferoute.security.token-pepper:dev-only-token-pepper-change-in-production-32bytes}") String pepper) {
        if (pepper == null || pepper.isBlank()) {
            throw new IllegalStateException("Token hashing pepper must not be blank");
        }
        byte[] bytes = pepper.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("Token hashing pepper must be at least 32 bytes");
        }
        this.pepperBytes = bytes;
    }

    public String hash(String rawValue) {
        if (rawValue == null || rawValue.isEmpty()) {
            throw new IllegalArgumentException("Value to hash must not be empty");
        }
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(pepperBytes, HMAC_SHA256));
            byte[] digest = mac.doFinal(rawValue.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to compute HMAC hash", ex);
        }
    }

    public boolean matches(String rawValue, String expectedHash) {
        if (rawValue == null || expectedHash == null) {
            return false;
        }
        String computed = hash(rawValue);
        return MessageDigest.isEqual(
                computed.getBytes(StandardCharsets.UTF_8),
                expectedHash.getBytes(StandardCharsets.UTF_8)
        );
    }
}
