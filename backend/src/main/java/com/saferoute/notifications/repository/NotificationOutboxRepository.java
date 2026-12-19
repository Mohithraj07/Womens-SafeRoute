package com.saferoute.notifications.repository;

import com.saferoute.notifications.entity.NotificationOutbox;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutbox, UUID> {

    List<NotificationOutbox> findByActivationTokenId(UUID activationTokenId);

    Optional<NotificationOutbox> findByChallengeId(UUID challengeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT n FROM NotificationOutbox n WHERE n.id = :id")
    Optional<NotificationOutbox> findByIdForUpdate(@Param("id") UUID id);

    @Query(value = """
            SELECT * FROM notification_outbox
            WHERE dispatch_status = 'PENDING'
              AND (next_retry_at IS NULL OR next_retry_at <= :now)
            ORDER BY created_at ASC
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<NotificationOutbox> claimPendingBatch(@Param("now") OffsetDateTime now, @Param("batchSize") int batchSize);

    @Query(value = """
            SELECT * FROM notification_outbox
            WHERE dispatch_status IN ('DISPATCHING', 'DISPATCH_COMMITTED')
              AND locked_at IS NOT NULL
              AND locked_at < :staleBefore
            ORDER BY locked_at ASC
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<NotificationOutbox> claimStaleInFlightBatch(@Param("staleBefore") OffsetDateTime staleBefore, @Param("batchSize") int batchSize);
}
