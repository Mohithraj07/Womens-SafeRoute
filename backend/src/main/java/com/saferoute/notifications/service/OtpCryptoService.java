package com.saferoute.notifications.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Cryptographic operations for Phase 3 recipient OTPs and encrypted outbox payloads:
 * - Keyed HMAC-SHA256 with constant-time verification
 * - AES-256-GCM authenticated encryption bound to AAD (activationTokenId|challengeId)
 */
@Service
public class OtpCryptoService {

    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;

    private final SecureRandom secureRandom = new SecureRandom();
    private final byte[] hmacPepper;
    private final String activeHmacKeyId;
    private final SecretKey aesKey;
    private final String activeEncKeyId;

    public OtpCryptoService(
            @Value("${saferoute.crypto.otp-hmac-pepper:dev-only-otp-hmac-pepper-change-in-production-32b!}") String hmacPepper,
            @Value("${saferoute.crypto.otp-hmac-key-id:hmac-v1}") String activeHmacKeyId,
            @Value("${saferoute.crypto.outbox-aes-key-base64:ZGV2LW9ubHktMzItYnl0ZS1hZXMta2V5LWxvY2FsISE=}") String aesKeyBase64,
            @Value("${saferoute.crypto.outbox-enc-key-id:aes-v1}") String activeEncKeyId) {
        if (hmacPepper == null || hmacPepper.isBlank()) {
            throw new IllegalStateException("OTP HMAC pepper must not be blank");
        }
        byte[] pepperBytes = hmacPepper.getBytes(StandardCharsets.UTF_8);
        if (pepperBytes.length < 32) {
            throw new IllegalStateException("OTP HMAC pepper must be at least 32 bytes");
        }
        this.hmacPepper = pepperBytes;
        this.activeHmacKeyId = activeHmacKeyId;
        if (aesKeyBase64 == null || aesKeyBase64.isBlank()) {
            throw new IllegalStateException("AES-256-GCM outbox key must not be blank");
        }
        byte[] rawAes = Base64.getDecoder().decode(aesKeyBase64.trim());
        if (rawAes.length != 32) {
            throw new IllegalStateException("AES-256-GCM outbox key must be exactly 32 bytes");
        }
        this.aesKey = new SecretKeySpec(rawAes, "AES");
        this.activeEncKeyId = activeEncKeyId;
    }

    public String generateSixDigitOtp() {
        int code = secureRandom.nextInt(1_000_000);
        return String.format("%06d", code);
    }

    public String generateHighEntropyToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String hmacSha256(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hmacPepper, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("HMAC-SHA256 computation failed", ex);
        }
    }

    public boolean constantTimeVerifyHmac(String candidateRaw, String expectedHex) {
        if (candidateRaw == null || expectedHex == null) {
            return false;
        }
        byte[] actual = hmacSha256(candidateRaw).getBytes(StandardCharsets.UTF_8);
        byte[] expected = expectedHex.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(actual, expected);
    }

    public String encryptOtp(String otp, UUID activationTokenId, UUID challengeId) {
        try {
            byte[] iv = new byte[GCM_IV_BYTES];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(buildAad(activationTokenId, challengeId));
            byte[] ct = cipher.doFinal(otp.getBytes(StandardCharsets.UTF_8));
            ByteBuffer buf = ByteBuffer.allocate(iv.length + ct.length);
            buf.put(iv);
            buf.put(ct);
            return Base64.getEncoder().encodeToString(buf.array());
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to encrypt OTP payload", ex);
        }
    }

    public String decryptOtp(String ciphertextBase64, UUID activationTokenId, UUID challengeId) {
        try {
            byte[] all = Base64.getDecoder().decode(ciphertextBase64);
            if (all.length <= GCM_IV_BYTES) {
                throw new IllegalArgumentException("Malformed ciphertext");
            }
            byte[] iv = new byte[GCM_IV_BYTES];
            byte[] ct = new byte[all.length - GCM_IV_BYTES];
            System.arraycopy(all, 0, iv, 0, GCM_IV_BYTES);
            System.arraycopy(all, GCM_IV_BYTES, ct, 0, ct.length);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(buildAad(activationTokenId, challengeId));
            byte[] plain = cipher.doFinal(ct);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to decrypt OTP payload", ex);
        }
    }

    private byte[] buildAad(UUID activationTokenId, UUID challengeId) {
        return (activationTokenId + "|" + challengeId).getBytes(StandardCharsets.UTF_8);
    }

    public String getActiveHmacKeyId() {
        return activeHmacKeyId;
    }

    public String getActiveEncKeyId() {
        return activeEncKeyId;
    }
}
