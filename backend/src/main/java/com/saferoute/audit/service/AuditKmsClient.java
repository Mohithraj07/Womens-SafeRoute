package com.saferoute.audit.service;

/**
 * Provider-neutral external KMS abstraction for audit pseudonymization envelope encryption
 * and key lifecycle operations. Never exposes raw KMS master key material.
 */
public interface AuditKmsClient {

    record KmsKeyMetadata(String keyId, String version, boolean active, boolean available) {}

    class KmsOperationException extends RuntimeException {
        private final boolean accessDenied;
        private final boolean timeout;

        public KmsOperationException(String message, boolean accessDenied, boolean timeout) {
            super(message);
            this.accessDenied = accessDenied;
            this.timeout = timeout;
        }

        public boolean isAccessDenied() { return accessDenied; }
        public boolean isTimeout() { return timeout; }
    }

    String providerName();

    boolean isLocalDevClient();

    boolean isAvailable();

    byte[] wrapDataKey(String keyUri, byte[] plaintextDataKey);

    byte[] unwrapDataKey(String keyUri, byte[] wrappedDataKey);

    KmsKeyMetadata rotateKey(String keyUri, String newKeyId);

    void revokeKey(String keyUri, String keyId);
}
