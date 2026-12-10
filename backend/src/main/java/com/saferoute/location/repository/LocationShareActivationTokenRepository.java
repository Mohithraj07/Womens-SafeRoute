package com.saferoute.location.repository;

import com.saferoute.location.entity.LocationShareActivationToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface LocationShareActivationTokenRepository extends JpaRepository<LocationShareActivationToken, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM LocationShareActivationToken t WHERE t.tokenHmac = :tokenHmac")
    Optional<LocationShareActivationToken> findByTokenHmacForUpdate(@Param("tokenHmac") String tokenHmac);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM LocationShareActivationToken t WHERE t.id = :id")
    Optional<LocationShareActivationToken> findByIdForUpdate(@Param("id") UUID id);
}
