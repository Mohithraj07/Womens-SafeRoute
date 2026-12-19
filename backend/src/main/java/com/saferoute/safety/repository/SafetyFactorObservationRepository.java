package com.saferoute.safety.repository;

import com.saferoute.safety.entity.SafetyFactorObservation;
import com.saferoute.safety.entity.VerificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface SafetyFactorObservationRepository extends JpaRepository<SafetyFactorObservation, UUID> {

    List<SafetyFactorObservation> findBySegmentGeohashIn(List<String> geohashes);

    List<SafetyFactorObservation> findBySegmentGeohashInAndVerificationStatusAndExpiresAtAfter(
            List<String> geohashes,
            VerificationStatus status,
            OffsetDateTime now);

    List<SafetyFactorObservation> findByVerificationStatusOrderByCreatedAtDesc(VerificationStatus status);

    List<SafetyFactorObservation> findBySubmittedByUserIdOrderByCreatedAtDesc(UUID userId);

    List<SafetyFactorObservation> findBySegmentGeohashInAndProvenanceAndExpiresAtAfter(
            List<String> segmentGeohashes,
            String provenance,
            OffsetDateTime now);

    List<SafetyFactorObservation> findByProvenanceAndSourceOsmIdIn(
            String provenance,
            List<String> sourceOsmIds);

    List<SafetyFactorObservation> findTop50ByOrderByCreatedAtDesc();
}
