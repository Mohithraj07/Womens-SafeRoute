package com.saferoute.location.repository;

import com.saferoute.location.entity.LocationUpdate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LocationUpdateRepository extends JpaRepository<LocationUpdate, UUID> {

    Optional<LocationUpdate> findTopByJourneyIdOrderByRecordedAtDesc(UUID journeyId);

    List<LocationUpdate> findByJourneyIdOrderByRecordedAtAsc(UUID journeyId);

    @Modifying
    @Query(value = """
            DELETE FROM location_updates
            WHERE id IN (
                SELECT lu.id
                FROM location_updates lu
                JOIN journeys j ON j.id = lu.journey_id
                WHERE j.status IN ('COMPLETED', 'CANCELLED')
                  AND j.ended_at IS NOT NULL
                  AND j.ended_at < :cutoff
                  AND j.incident_hold = FALSE
                  AND lu.incident_hold = FALSE
                  AND NOT EXISTS (
                      SELECT 1 FROM incident_evidence_holds h
                      WHERE h.journey_id = j.id AND h.active = TRUE AND h.retain_until > NOW()
                  )
                ORDER BY lu.recorded_at ASC
                LIMIT :batchSize
            )
            """, nativeQuery = true)
    int deleteExpiredBatch(@Param("cutoff") OffsetDateTime cutoff, @Param("batchSize") int batchSize);

    @Query(value = """
            SELECT MIN(j.ended_at)
            FROM location_updates lu
            JOIN journeys j ON j.id = lu.journey_id
            WHERE j.status IN ('COMPLETED', 'CANCELLED')
              AND j.ended_at IS NOT NULL
              AND j.incident_hold = FALSE
              AND lu.incident_hold = FALSE
              AND NOT EXISTS (
                  SELECT 1 FROM incident_evidence_holds h
                  WHERE h.journey_id = j.id AND h.active = TRUE AND h.retain_until > NOW()
              )
            """, nativeQuery = true)
    Optional<OffsetDateTime> findOldestPurgeableJourneyEndedAt();
}
