package com.saferoute.common.monitoring;

import com.saferoute.audit.service.AuditKmsClient;
import com.saferoute.location.service.GpsRetentionService;
import com.saferoute.location.service.RecipientWebSocketRegistry;
import com.saferoute.notifications.service.SmsGatewayAdapter;
import com.saferoute.routing.service.RoutingService;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

@Component("saferouteDependencies")
public class SafeRouteHealthAndMetrics implements HealthIndicator {

    private final RoutingService routingService;
    private final SmsGatewayAdapter smsGatewayAdapter;
    private final AuditKmsClient auditKmsClient;
    private final String fencingDriver;
    private final String appEnvironment;

    public SafeRouteHealthAndMetrics(
            RoutingService routingService,
            SmsGatewayAdapter smsGatewayAdapter,
            AuditKmsClient auditKmsClient,
            RecipientWebSocketRegistry wsRegistry,
            GpsRetentionService gpsRetentionService,
            MeterRegistry meterRegistry,
            @Value("${saferoute.fencing.driver:local}") String fencingDriver,
            @Value("${saferoute.environment:development}") String appEnvironment) {
        this.routingService = routingService;
        this.smsGatewayAdapter = smsGatewayAdapter;
        this.auditKmsClient = auditKmsClient;
        this.fencingDriver = fencingDriver;
        this.appEnvironment = appEnvironment;

        Gauge.builder("saferoute.ws.active_sessions", wsRegistry, RecipientWebSocketRegistry::activeCount)
                .description("Active recipient WebSocket sessions on this node")
                .register(meterRegistry);
        Gauge.builder("saferoute.gps.purged_total", gpsRetentionService, GpsRetentionService::getTotalPurgedCount)
                .description("Total expired raw GPS records purged")
                .register(meterRegistry);
        Gauge.builder("saferoute.gps.purge_failures", gpsRetentionService, GpsRetentionService::getConsecutiveFailures)
                .description("Consecutive GPS retention purge failures")
                .register(meterRegistry);
    }

    @Override
    public Health health() {
        boolean kmsOk = auditKmsClient.isAvailable();
        Health.Builder builder = kmsOk ? Health.up() : Health.down();
        return builder
                .withDetail("environment", appEnvironment)
                .withDetail("routingProvider", routingService.activeProvider().providerName())
                .withDetail("smsProvider", smsGatewayAdapter.providerName())
                .withDetail("kmsProvider", auditKmsClient.providerName())
                .withDetail("kmsAvailable", kmsOk)
                .withDetail("fencingDriver", fencingDriver)
                .build();
    }
}
