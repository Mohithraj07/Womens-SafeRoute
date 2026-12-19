package com.saferoute.routing.controller;

import com.saferoute.common.dto.ApiResponse;
import com.saferoute.routing.dto.RouteCalculationRequest;
import com.saferoute.routing.service.RoutingProvider;
import com.saferoute.routing.service.RoutingService;
import com.saferoute.safety.dto.ScoredRouteDto;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/routes")
public class RoutingController {

    private final RoutingService routingService;

    public RoutingController(RoutingService routingService) {
        this.routingService = routingService;
    }

    @PostMapping("/calculate")
    public ResponseEntity<ApiResponse<List<ScoredRouteDto>>> calculateRoutes(
            @Valid @RequestBody RouteCalculationRequest request) {
        List<ScoredRouteDto> routes = routingService.calculateAndScoreRoutes(request);
        return ResponseEntity.ok(ApiResponse.ok("Routes calculated and scored", routes));
    }

    @GetMapping("/health")
    public ResponseEntity<ApiResponse<Map<String, Object>>> routingHealth() {
        RoutingProvider provider = routingService.activeProvider();
        boolean healthy = provider.isHealthy();
        return ResponseEntity.ok(ApiResponse.ok("Routing health checked", Map.of(
                "provider", provider.providerName(),
                "healthy", healthy,
                "attribution", "© OpenStreetMap contributors (ODbL)"
        )));
    }
}
