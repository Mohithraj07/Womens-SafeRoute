package com.saferoute.location.repository;

import com.saferoute.location.entity.LeaseState;
import com.saferoute.location.entity.WsGatewayLease;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WsGatewayLeaseRepository extends JpaRepository<WsGatewayLease, String> {
    List<WsGatewayLease> findByLeaseStateNot(LeaseState state);
}
