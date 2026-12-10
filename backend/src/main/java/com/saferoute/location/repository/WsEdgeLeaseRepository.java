package com.saferoute.location.repository;

import com.saferoute.location.entity.LeaseState;
import com.saferoute.location.entity.WsEdgeLease;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WsEdgeLeaseRepository extends JpaRepository<WsEdgeLease, String> {
    List<WsEdgeLease> findByLeaseStateNot(LeaseState state);
}
