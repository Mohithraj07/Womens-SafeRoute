package com.saferoute.audit.repository;

import com.saferoute.audit.entity.AuditPseudonymAccessLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AuditPseudonymAccessLogRepository extends JpaRepository<AuditPseudonymAccessLog, UUID> {
    List<AuditPseudonymAccessLog> findByKeyIdOrderByAccessedAtDesc(String keyId);
    List<AuditPseudonymAccessLog> findByActorIdOrderByAccessedAtDesc(UUID actorId);
}
