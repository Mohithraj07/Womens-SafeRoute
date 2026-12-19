package com.saferoute.location.repository;

import com.saferoute.location.entity.LocationShare;
import com.saferoute.location.entity.RecipientAccessSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecipientAccessSessionRepository extends JpaRepository<RecipientAccessSession, UUID> {
    Optional<RecipientAccessSession> findByIdAndRevocationState(UUID id, LocationShare.RevocationState state);
    List<RecipientAccessSession> findByShareIdAndRevocationState(UUID shareId, LocationShare.RevocationState state);
}
