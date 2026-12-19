package com.saferoute.journeys.repository;

import com.saferoute.journeys.entity.RouteDeviationEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RouteDeviationEventRepository extends JpaRepository<RouteDeviationEvent, UUID> {
    List<RouteDeviationEvent> findByJourneyIdOrderByDetectedAtDesc(UUID journeyId);
}
