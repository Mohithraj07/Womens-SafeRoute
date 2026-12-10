package com.saferoute.incidents.repository;

import com.saferoute.incidents.entity.IncidentEvidenceHold;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface IncidentEvidenceHoldRepository extends JpaRepository<IncidentEvidenceHold, UUID> {
    List<IncidentEvidenceHold> findByJourneyIdAndActiveTrue(UUID journeyId);
}
