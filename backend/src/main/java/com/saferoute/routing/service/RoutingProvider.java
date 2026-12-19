package com.saferoute.routing.service;

import com.saferoute.routing.dto.RouteCalculationRequest;
import com.saferoute.routing.dto.RouteCandidate;

import java.util.List;

public interface RoutingProvider {

    String providerName();

    List<RouteCandidate> calculateRoutes(RouteCalculationRequest request);

    boolean isHealthy();
}
