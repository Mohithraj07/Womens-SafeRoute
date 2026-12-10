package com.saferoute.audit.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Development/test-only in-memory KMS client. Rejected at startup in production.
 */
@Component
@ConditionalOnProperty(name = "saferoute.kms.provider", havingValue = "local", matchIfMissing = true)
public class DevLocalAuditKmsClient implements AuditKmsClient {

    private final SecretKey localMasterKey;
    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, Boolean> revokedKeys = new ConcurrentHashMap<>();

    public DevLocalAuditKmsClient() {
        byte[] devMaster = new byte[32];
        secureRandom.nextBytes(devMaster);
        this.localMasterKey = new SecretKeySpec(devMaster, "AES");
    }

    @Override
    public String providerName() {
        return "local-dev-kms";
    }

    @Override
    public boolean isLocalDevClient() {
        return true;
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public byte[] wrapDataKey(String keyUri, byte[] plaintextDataKey) {
        if (Boolean.TRUE.equals(revokedKeys.get(keyUri))) {
            throw new KmsOperationException("KMS key is revoked", true, false);
        }
        try {
            byte[] iv = new byte[12];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, localMasterKey, new GCMParameterSpec(128, iv));
            byte[] ct = cipher.doFinal(plaintextDataKey);
            return ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array();
        } catch (Exception ex) {
            throw new KmsOperationException("Local KMS wrap failed", false, false);
        }
    }

    @Override
    public byte[] unwrapDataKey(String keyUri, byte[] wrappedDataKey) {
        if (Boolean.TRUE.equals(revokedKeys.get(keyUri))) {
            throw new KmsOperationException("KMS key is revoked", true, false);
        }
        try {
            ByteBuffer buf = ByteBuffer.wrap(wrappedDataKey);
            byte[] iv = new byte[12];
            buf.get(iv);
            byte[] ct = new byte[buf.remaining()];
            buf.get(ct);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, localMasterKey, new GCMParameterSpec(128, iv));
            return cipher.doFinal(ct);
        } catch (Exception ex) {
            throw new KmsOperationException("Local KMS unwrap failed", false, false);
        }
    }

    @Override
    public KmsKeyMetadata rotateKey(String keyUri, String newKeyId) {
        return new KmsKeyMetadata(newKeyId, "v-" + System.currentTimeMillis(), true, true);
    }

    @Override
    public void revokeKey(String keyUri, String keyId) {
        revokedKeys.put(keyUri, true);
    }
}
