package com.saferoute.common.controller;

import com.saferoute.common.dto.ApiResponse;
import com.saferoute.common.dto.HealthStatusDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@RestController
@RequestMapping("/api/v1/health")
@Tag(name = "Health", description = "System health and readiness endpoints")
public class HealthController {

    private final String environment;

    public HealthController(@Value("${saferoute.environment:development}") String environment) {
        this.environment = environment;
    }

    @GetMapping
    @Operation(summary = "Application health check", description = "Returns basic service status and environment metadata")
    public ResponseEntity<ApiResponse<HealthStatusDto>> health() {
        HealthStatusDto status = new HealthStatusDto(
                "UP",
                "womens-saferoute-backend",
                "0.1.0-SNAPSHOT",
                environment,
                OffsetDateTime.now(ZoneOffset.UTC)
        );
        return ResponseEntity.ok(ApiResponse.ok("Service is operational", status));
    }
}
