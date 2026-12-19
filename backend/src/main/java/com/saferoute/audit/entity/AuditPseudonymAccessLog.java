package com.saferoute.audit.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "audit_pseudonym_access_logs")
public class AuditPseudonymAccessLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "key_id", nullable = false, length = 64)
    private String keyId;

    @Column(name = "actor_id", nullable = false)
    private UUID actorId;

    @Column(name = "procedure_reference", nullable = false, length = 128)
    private String procedureReference;

    @Column(name = "reason", nullable = false, length = 255)
    private String reason;

    @Column(name = "operation_type", nullable = false, length = 64)
    private String operationType = "REIDENTIFY";

    @Column(name = "authorization_decision", nullable = false, length = 32)
    private String authorizationDecision = "DENIED";

    @Column(name = "correlation_id", length = 128)
    private String correlationId;

    @Column(name = "accessed_at", nullable = false)
    private OffsetDateTime accessedAt = OffsetDateTime.now(ZoneOffset.UTC);

    public UUID getId() { return id; }
    public String getKeyId() { return keyId; }
    public void setKeyId(String keyId) { this.keyId = keyId; }
    public UUID getActorId() { return actorId; }
    public void setActorId(UUID actorId) { this.actorId = actorId; }
    public String getProcedureReference() { return procedureReference; }
    public void setProcedureReference(String procedureReference) { this.procedureReference = procedureReference; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getOperationType() { return operationType; }
    public void setOperationType(String operationType) { this.operationType = operationType; }
    public String getAuthorizationDecision() { return authorizationDecision; }
    public void setAuthorizationDecision(String authorizationDecision) { this.authorizationDecision = authorizationDecision; }
    public String getCorrelationId() { return correlationId; }
    public void setCorrelationId(String correlationId) { this.correlationId = correlationId; }
    public OffsetDateTime getAccessedAt() { return accessedAt; }
    public void setAccessedAt(OffsetDateTime accessedAt) { this.accessedAt = accessedAt; }
}
