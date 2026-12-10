package com.saferoute.contacts.repository;

import com.saferoute.contacts.entity.EmergencyContact;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmergencyContactRepository extends JpaRepository<EmergencyContact, UUID> {

    Optional<EmergencyContact> findByIdAndOwnerUserId(UUID id, UUID ownerUserId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM EmergencyContact c WHERE c.ownerUserId = :ownerUserId ORDER BY c.active DESC, c.priorityOrder ASC NULLS LAST, c.createdAt ASC")
    List<EmergencyContact> findAllByOwnerUserIdForUpdate(@Param("ownerUserId") UUID ownerUserId);

    List<EmergencyContact> findAllByOwnerUserIdOrderByActiveDescPriorityOrderAscCreatedAtAsc(UUID ownerUserId);

    boolean existsByOwnerUserIdAndNormalizedPhoneNumber(UUID ownerUserId, String normalizedPhoneNumber);

    long countByOwnerUserIdAndActiveTrue(UUID ownerUserId);
}
