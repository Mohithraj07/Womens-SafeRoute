package com.saferoute.sos.repository;

import com.saferoute.sos.entity.SosEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SosEventRepository extends JpaRepository<SosEvent, UUID> {

    List<SosEvent> findByUserIdOrderByActivatedAtDesc(UUID userId);

    Optional<SosEvent> findByIdAndUserId(UUID id, UUID userId);
}
