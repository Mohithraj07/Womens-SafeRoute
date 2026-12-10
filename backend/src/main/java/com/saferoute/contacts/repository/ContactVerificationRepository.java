package com.saferoute.contacts.repository;

import com.saferoute.contacts.entity.ContactVerification;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface ContactVerificationRepository extends JpaRepository<ContactVerification, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM ContactVerification v WHERE v.contactId = :contactId AND v.ownerUserId = :ownerUserId AND v.consumedAt IS NULL ORDER BY v.createdAt DESC LIMIT 1")
    Optional<ContactVerification> findLatestUnconsumedForUpdate(
            @Param("contactId") UUID contactId,
            @Param("ownerUserId") UUID ownerUserId);

    @Modifying
    @Query("UPDATE ContactVerification v SET v.consumedAt = :now WHERE v.contactId = :contactId AND v.ownerUserId = :ownerUserId AND v.consumedAt IS NULL")
    int invalidatePendingForContact(
            @Param("contactId") UUID contactId,
            @Param("ownerUserId") UUID ownerUserId,
            @Param("now") OffsetDateTime now);
}
