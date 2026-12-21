package com.saferoute.sos.repository;

import com.saferoute.sos.entity.SosDeliveryStatus;
import com.saferoute.sos.entity.SosNotificationDelivery;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SosNotificationDeliveryRepository extends JpaRepository<SosNotificationDelivery, UUID> {

    List<SosNotificationDelivery> findBySosEventIdOrderByCreatedAtAsc(UUID sosEventId);

    Optional<SosNotificationDelivery> findByIdempotencyKey(String idempotencyKey);

    boolean existsByIdempotencyKey(String idempotencyKey);

    List<SosNotificationDelivery> findBySosEventIdAndStatusIn(UUID sosEventId, List<SosDeliveryStatus> statuses);

    List<SosNotificationDelivery> findTop50ByStatusInAndNextRetryAtLessThanEqualAndRetryCountLessThanOrderByNextRetryAtAsc(
            List<SosDeliveryStatus> statuses,
            OffsetDateTime now,
            int maxRetries
    );

    List<SosNotificationDelivery> findByUserIdOrderByCreatedAtDesc(UUID userId);

    Optional<SosNotificationDelivery> findByIdAndUserId(UUID id, UUID userId);

    long countByUserIdAndReadAtIsNull(UUID userId);

    @Modifying
    @Query("UPDATE SosNotificationDelivery d SET d.readAt = :now WHERE d.userId = :userId AND d.readAt IS NULL")
    int markAllAsReadByUserId(@Param("userId") UUID userId, @Param("now") OffsetDateTime now);
}
