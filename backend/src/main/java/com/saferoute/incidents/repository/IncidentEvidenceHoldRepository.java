package com.saferoute.incidents.repository;

import com.saferoute.incidents.entity.IncidentEvidenceHold;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface IncidentEvidenceHoldRepository extends JpaRepository<IncidentEvidenceHold, UUID> {
    List<IncidentEvidenceHold> findByJourneyIdAndActiveTrue(UUID journeyId);

    @Modifying
    @Query(value = """
            UPDATE incident_evidence_holds
            SET active = FALSE, released_at = :now
            WHERE active = TRUE AND retain_until <= :now
            """, nativeQuery = true)
    int releaseExpiredHolds(@Param("now") OffsetDateTime now);

    @Modifying
    @Query(value = """
            UPDATE journeys j
            SET incident_hold = FALSE
            WHERE j.incident_hold = TRUE
              AND NOT EXISTS (
                  SELECT 1 FROM incident_evidence_holds h
                  WHERE h.journey_id = j.id AND h.active = TRUE AND h.retain_until > :now
              )
            """, nativeQuery = true)
    int clearExpiredJourneyHolds(@Param("now") OffsetDateTime now);

    @Modifying
    @Query(value = """
            UPDATE location_updates lu
            SET incident_hold = FALSE
            WHERE lu.incident_hold = TRUE
              AND NOT EXISTS (
                  SELECT 1 FROM incident_evidence_holds h
                  WHERE h.journey_id = lu.journey_id AND h.active = TRUE AND h.retain_until > :now
              )
            """, nativeQuery = true)
    int clearExpiredLocationHolds(@Param("now") OffsetDateTime now);
}
