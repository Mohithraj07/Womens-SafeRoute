package com.saferoute.location.repository;

import com.saferoute.location.entity.RevocationWatermark;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface RevocationWatermarkRepository extends JpaRepository<RevocationWatermark, Integer> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM RevocationWatermark w WHERE w.id = 1")
    Optional<RevocationWatermark> findSingletonForUpdate();
}
