package com.saferoute.safety.repository;

import com.saferoute.safety.entity.SafetyImportRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SafetyImportRunRepository extends JpaRepository<SafetyImportRun, UUID> {
    List<SafetyImportRun> findTop20ByOrderByStartedAtDesc();
}
