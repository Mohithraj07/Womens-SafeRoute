package com.saferoute.journeys.repository;

import com.saferoute.journeys.entity.Journey;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JourneyRepository extends JpaRepository<Journey, UUID> {

    List<Journey> findByOwnerUserIdOrderByCreatedAtDesc(UUID ownerUserId);

    Optional<Journey> findByIdAndOwnerUserId(UUID id, UUID ownerUserId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT j FROM Journey j WHERE j.id = :id AND j.ownerUserId = :ownerUserId")
    Optional<Journey> findByIdAndOwnerUserIdForUpdate(
            @Param("id") UUID id,
            @Param("ownerUserId") UUID ownerUserId
    );
}
