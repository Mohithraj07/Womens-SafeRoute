package com.saferoute.audit.service;

import com.saferoute.audit.entity.AuditPseudonymAccessLog;
import com.saferoute.audit.entity.AuditPseudonymKey;
import com.saferoute.audit.entity.RecipientAccessAuditLog;
import com.saferoute.audit.repository.AuditPseudonymAccessLogRepository;
import com.saferoute.audit.repository.AuditPseudonymKeyRepository;
import com.saferoute.audit.repository.RecipientAccessAuditLogRepository;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Audit pseudonymization, tamper-evident hash-chain, persistent access-logging,
 * and key lifecycle management service.
 * Note: Pseudonymized records remain regulated personal data while re-identification keys exist,
 * and backup copies age out per infrastructure retention before destruction is complete.
 */
@Service
public class AuditPseudonymizationService {

    private static final String GENESIS_HASH = "0000000000000000000000000000000000000000000000000000000000000000";

    private final RecipientAccessAuditLogRepository auditLogRepository;
    private final AuditPseudonymKeyRepository keyRepository;
    private final AuditPseudonymAccessLogRepository accessLogRepository;
    private final TransactionTemplate txTemplate;
    private final Map<String, byte[]> keyRing = new ConcurrentHashMap<>();
    private final String appEnvironment;
    private final String kmsKeyUri;
    private final AuditKmsClient kmsClient;
    private volatile String activeKeyId;
    private final long auditRetentionDays;

    public AuditPseudonymizationService(
            RecipientAccessAuditLogRepository auditLogRepository,
            AuditPseudonymKeyRepository keyRepository,
            AuditPseudonymAccessLogRepository accessLogRepository,
            PlatformTransactionManager txManager,
            String keyBase64,
            String activeKeyId,
            long auditRetentionDays,
            String appEnvironment,
            String kmsKeyUri) {
        this(auditLogRepository, keyRepository, accessLogRepository, txManager,
                keyBase64, activeKeyId, auditRetentionDays, appEnvironment, kmsKeyUri,
                new DevLocalAuditKmsClient());
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AuditPseudonymizationService(
            RecipientAccessAuditLogRepository auditLogRepository,
            AuditPseudonymKeyRepository keyRepository,
            AuditPseudonymAccessLogRepository accessLogRepository,
            PlatformTransactionManager txManager,
            @Value("${saferoute.crypto.audit-pseudonym-key-base64:ZGV2LW9ubHktMzItYnl0ZS1hdWRpdC1wc2V1ZG9ueW0taw==}") String keyBase64,
            @Value("${saferoute.crypto.audit-pseudonym-key-id:audit-key-v1}") String activeKeyId,
            @Value("${saferoute.retention.audit-retention-days:365}") long auditRetentionDays,
            @Value("${saferoute.environment:development}") String appEnvironment,
            @Value("${saferoute.kms.audit-key-uri:}") String kmsKeyUri,
            AuditKmsClient kmsClient) {
        this.auditLogRepository = auditLogRepository;
        this.keyRepository = keyRepository;
        this.accessLogRepository = accessLogRepository;
        this.txTemplate = new TransactionTemplate(txManager);
        this.activeKeyId = activeKeyId;
        this.auditRetentionDays = auditRetentionDays;
        this.appEnvironment = appEnvironment;
        this.kmsKeyUri = kmsKeyUri;
        this.kmsClient = kmsClient;
        this.keyRing.put(activeKeyId, Base64.getDecoder().decode(keyBase64));
    }

    @PostConstruct
    public void validateProductionKmsConfiguration() {
        if ("production".equalsIgnoreCase(appEnvironment) && (kmsKeyUri == null || kmsKeyUri.isBlank())) {
            throw new IllegalStateException("Production audit pseudonymization requires external KMS (saferoute.kms.audit-key-uri)");
        }
    }

    @Transactional
    public AuditPseudonymKey registerAndActivateKey(String keyId, byte[] externalKeyMaterial) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        keyRepository.findFirstByActiveTrueOrderByCreatedAtDesc().ifPresent(prev -> {
            prev.setActive(false);
            prev.setRetiredAt(now);
            keyRepository.save(prev);
        });

        if (externalKeyMaterial != null && kmsKeyUri != null && !kmsKeyUri.isBlank() && !kmsClient.isLocalDevClient()) {
            kmsClient.wrapDataKey(kmsKeyUri, externalKeyMaterial);
        }
        AuditPseudonymKey entity = new AuditPseudonymKey();
        entity.setKeyId(keyId);
        // Never store plaintext key material in DB; store KMS/key-reference metadata only
        entity.setEncryptedKeyMaterial("kms-ref:" + kmsClient.providerName() + ":"
                + (kmsKeyUri != null && !kmsKeyUri.isBlank() ? kmsKeyUri : "dev-keyring") + ":" + keyId);
        entity.setActive(true);
        entity.setRetainUntil(now.plusDays(auditRetentionDays));
        AuditPseudonymKey saved = keyRepository.save(entity);

        if (externalKeyMaterial != null) {
            keyRing.put(keyId, externalKeyMaterial);
        }
        this.activeKeyId = keyId;
        return saved;
    }

    @Transactional
    public AuditPseudonymKey rotateKey(String newKeyId, byte[] newKeyMaterial, UUID actorId, String correlationId) {
        recordAccessLog(activeKeyId, actorId, "KEY_ROTATION", "ALLOWED", "ADMIN_ROTATION", "Rotate to " + newKeyId, correlationId);
        return registerAndActivateKey(newKeyId, newKeyMaterial);
    }

    @Transactional
    public AuditPseudonymKey retireKey(String keyId, UUID actorId, String correlationId) {
        AuditPseudonymKey key = keyRepository.findByKeyIdForUpdate(keyId)
                .orElseThrow(() -> new IllegalArgumentException("Key not found: " + keyId));
        key.setActive(false);
        if (key.getRetiredAt() == null) {
            key.setRetiredAt(OffsetDateTime.now(ZoneOffset.UTC));
        }
        recordAccessLog(keyId, actorId, "KEY_RETIRE", "ALLOWED", "ADMIN_RETIRE", "Retire key", correlationId);
        return keyRepository.save(key);
    }

    @Transactional
    public AuditPseudonymKey destroyKey(String keyId, UUID actorId, String correlationId) {
        AuditPseudonymKey key = keyRepository.findByKeyIdForUpdate(keyId)
                .orElseThrow(() -> new IllegalArgumentException("Key not found: " + keyId));
        if (key.isActive()) {
            throw new IllegalStateException("Cannot destroy an active key; rotate or retire first");
        }
        if (kmsKeyUri != null && !kmsKeyUri.isBlank() && !kmsClient.isLocalDevClient()) {
            kmsClient.revokeKey(kmsKeyUri, keyId);
        }
        key.setDestroyedAt(OffsetDateTime.now(ZoneOffset.UTC));
        keyRing.remove(keyId);
        recordAccessLog(keyId, actorId, "KEY_DESTROY", "ALLOWED", "RETENTION_DESTRUCTION",
                "Cryptographic key destroyed (backups age out per backup retention policy)", correlationId);
        return keyRepository.save(key);
    }

    public record ReidentificationResult(
            UUID auditRecordId,
            String keyId,
            String ownerPseudonym,
            boolean authorized,
            boolean keyAvailable
    ) {}

    public ReidentificationResult reidentifyWithAuthorization(
            UUID auditRecordId,
            UUID actorId,
            boolean hasSecurityRole,
            String procedureRef,
            String reason,
            String correlationId) {

        RecipientAccessAuditLog entry = auditLogRepository.findById(auditRecordId)
                .orElseThrow(() -> new IllegalArgumentException("Audit record not found"));
        String keyId = entry.getPseudonymKeyId() != null ? entry.getPseudonymKeyId() : activeKeyId;

        if (!hasSecurityRole) {
            txTemplate.executeWithoutResult(s -> recordAccessLog(
                    keyId, actorId, "REIDENTIFY", "DENIED", procedureRef, reason, correlationId));
            throw new AccessDeniedException("Restricted to authorized security procedures");
        }

        AuditPseudonymKey keyEntity = keyRepository.findById(keyId).orElse(null);
        boolean keyDestroyed = keyEntity != null && keyEntity.getDestroyedAt() != null;
        if (keyDestroyed || !keyRing.containsKey(keyId)) {
            txTemplate.executeWithoutResult(s -> recordAccessLog(
                    keyId, actorId, "REIDENTIFY", "DENIED_KEY_UNAVAILABLE", procedureRef, reason, correlationId));
            return new ReidentificationResult(auditRecordId, keyId, entry.getOwnerUserRef(), true, false);
        }

        txTemplate.executeWithoutResult(s -> recordAccessLog(
                keyId, actorId, "REIDENTIFY", "ALLOWED", procedureRef, reason, correlationId));
        return new ReidentificationResult(auditRecordId, keyId, entry.getOwnerUserRef(), true, true);
    }

    @Transactional
    public RecipientAccessAuditLog recordEvent(UUID shareId, UUID ownerUserId, UUID contactId, String eventType) {
        String prevHash = auditLogRepository.findTopByOrderByCreatedAtDesc()
                .map(RecipientAccessAuditLog::getRecordHash)
                .orElse(GENESIS_HASH);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        RecipientAccessAuditLog entry = new RecipientAccessAuditLog();
        entry.setShareId(shareId);
        entry.setOwnerUserRef(ownerUserId.toString());
        entry.setContactRef(contactId.toString());
        entry.setPseudonymized(false);
        entry.setEventType(eventType);
        entry.setPrevRecordHash(prevHash);
        entry.setRetainUntil(now.plusDays(auditRetentionDays));
        entry.setCreatedAt(now);
        entry.setRecordHash(computeRecordHash(prevHash, shareId, eventType, now));
        return auditLogRepository.save(entry);
    }

    @Transactional
    public int pseudonymizeUserAuditRecords(UUID ownerUserId) {
        List<RecipientAccessAuditLog> records = auditLogRepository.findByOwnerUserRef(ownerUserId.toString());
        String keyId = this.activeKeyId;
        String pseudoOwner = pseudonymizeIdentifier("owner:" + ownerUserId, keyId);
        for (RecipientAccessAuditLog logEntry : records) {
            if (!logEntry.isPseudonymized()) {
                logEntry.setOwnerUserRef(pseudoOwner);
                logEntry.setContactRef(pseudonymizeIdentifier("contact:" + logEntry.getContactRef(), keyId));
                logEntry.setPseudonymized(true);
                logEntry.setPseudonymKeyId(keyId);
                auditLogRepository.save(logEntry);
            }
        }
        return records.size();
    }

    public String pseudonymizeIdentifier(String raw) {
        return pseudonymizeIdentifier(raw, activeKeyId);
    }

    public String pseudonymizeIdentifier(String raw, String keyId) {
        byte[] keyBytes = keyRing.get(keyId);
        if (keyBytes == null) {
            throw new IllegalStateException("Audit pseudonym key unavailable or destroyed: " + keyId);
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(keyBytes, "HmacSHA256"));
            byte[] digest = mac.doFinal(raw.getBytes(StandardCharsets.UTF_8));
            return "ps_" + keyId + "_" + HexFormat.of().formatHex(digest).substring(0, 32);
        } catch (Exception ex) {
            throw new IllegalStateException("Audit pseudonymization failed", ex);
        }
    }

    private void recordAccessLog(
            String keyId,
            UUID actorId,
            String operationType,
            String decision,
            String procedureRef,
            String reason,
            String correlationId) {
        AuditPseudonymAccessLog accessLog = new AuditPseudonymAccessLog();
        accessLog.setKeyId(keyId);
        accessLog.setActorId(actorId);
        accessLog.setOperationType(operationType);
        accessLog.setAuthorizationDecision(decision);
        accessLog.setProcedureReference(procedureRef != null ? procedureRef : "UNSPECIFIED");
        accessLog.setReason(reason != null ? reason : "UNSPECIFIED");
        accessLog.setCorrelationId(correlationId);
        accessLogRepository.save(accessLog);
    }

    private String computeRecordHash(String prevHash, UUID shareId, String eventType, OffsetDateTime createdAt) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            String payload = prevHash + "|" + shareId + "|" + eventType + "|" + createdAt.toInstant().toEpochMilli();
            return HexFormat.of().formatHex(md.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to compute audit hash", ex);
        }
    }

    public String getActiveKeyId() {
        return activeKeyId;
    }
}
