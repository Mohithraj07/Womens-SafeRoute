package com.saferoute.location.repository;

import com.saferoute.location.entity.LocationShare;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LocationShareRepository extends JpaRepository<LocationShare, UUID> {
    Optional<LocationShare> findByIdAndOwnerUserId(UUID id, UUID ownerUserId);
    List<LocationShare> findByJourneyIdAndOwnerUserId(UUID journeyId, UUID ownerUserId);
    List<LocationShare> findByJourneyIdAndRevocationState(UUID journeyId, LocationShare.RevocationState state);
    List<LocationShare> findByContactIdAndRevocationState(UUID contactId, LocationShare.RevocationState state);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ls FROM LocationShare ls WHERE ls.id = :id AND ls.ownerUserId = :ownerUserId")
    Optional<LocationShare> findByIdAndOwnerUserIdForUpdate(
            @Param("id") UUID id,
            @Param("ownerUserId") UUID ownerUserId);
}
