package com.saferoute.journeys.repository;

import com.saferoute.journeys.entity.JourneyRoute;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JourneyRouteRepository extends JpaRepository<JourneyRoute, UUID> {
    List<JourneyRoute> findByJourneyIdOrderByBalancedScoreDesc(UUID journeyId);
    Optional<JourneyRoute> findByIdAndJourneyId(UUID id, UUID journeyId);
}
