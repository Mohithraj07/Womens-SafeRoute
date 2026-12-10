package com.saferoute.location.repository;

import com.saferoute.location.entity.RevocationEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RevocationEventRepository extends JpaRepository<RevocationEvent, Long> {
    List<RevocationEvent> findByEventIdGreaterThanOrderByEventIdAsc(long eventId);
}
