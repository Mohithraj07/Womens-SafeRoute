package com.saferoute.audit.repository;

import com.saferoute.audit.entity.RecipientAccessAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecipientAccessAuditLogRepository extends JpaRepository<RecipientAccessAuditLog, UUID> {
    Optional<RecipientAccessAuditLog> findTopByOrderByCreatedAtDesc();
    List<RecipientAccessAuditLog> findByOwnerUserRef(String ownerUserRef);
    List<RecipientAccessAuditLog> findByShareIdOrderByCreatedAtDesc(UUID shareId);
    long deleteByRetainUntilBefore(OffsetDateTime cutoff);
}
