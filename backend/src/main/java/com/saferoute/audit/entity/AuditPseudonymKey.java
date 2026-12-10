package com.saferoute.audit.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "audit_pseudonym_keys")
public class AuditPseudonymKey {

    @Id
    @Column(name = "key_id", length = 64)
    private String keyId;

    @Column(name = "encrypted_key_material", nullable = false, columnDefinition = "TEXT")
    private String encryptedKeyMaterial;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "retain_until")
    private OffsetDateTime retainUntil;

    @Column(name = "destroyed_at")
    private OffsetDateTime destroyedAt;

    @Column(name = "retired_at")
    private OffsetDateTime retiredAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC);

    public String getKeyId() { return keyId; }
    public void setKeyId(String keyId) { this.keyId = keyId; }
    public String getEncryptedKeyMaterial() { return encryptedKeyMaterial; }
    public void setEncryptedKeyMaterial(String encryptedKeyMaterial) { this.encryptedKeyMaterial = encryptedKeyMaterial; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public OffsetDateTime getRetainUntil() { return retainUntil; }
    public void setRetainUntil(OffsetDateTime retainUntil) { this.retainUntil = retainUntil; }
    public OffsetDateTime getDestroyedAt() { return destroyedAt; }
    public void setDestroyedAt(OffsetDateTime destroyedAt) { this.destroyedAt = destroyedAt; }
    public OffsetDateTime getRetiredAt() { return retiredAt; }
    public void setRetiredAt(OffsetDateTime retiredAt) { this.retiredAt = retiredAt; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
