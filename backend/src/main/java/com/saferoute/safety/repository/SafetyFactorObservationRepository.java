package com.saferoute.safety.repository;

import com.saferoute.safety.entity.SafetyFactorObservation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SafetyFactorObservationRepository extends JpaRepository<SafetyFactorObservation, UUID> {
    List<SafetyFactorObservation> findBySegmentGeohashIn(List<String> geohashes);
}
