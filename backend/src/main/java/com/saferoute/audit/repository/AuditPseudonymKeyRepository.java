package com.saferoute.audit.repository;

import com.saferoute.audit.entity.AuditPseudonymKey;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AuditPseudonymKeyRepository extends JpaRepository<AuditPseudonymKey, String> {

    Optional<AuditPseudonymKey> findFirstByActiveTrueOrderByCreatedAtDesc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT k FROM AuditPseudonymKey k WHERE k.keyId = :keyId")
    Optional<AuditPseudonymKey> findByKeyIdForUpdate(@Param("keyId") String keyId);
}
