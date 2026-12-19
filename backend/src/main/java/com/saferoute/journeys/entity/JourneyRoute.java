package com.saferoute.journeys.entity;

import com.saferoute.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "journey_routes")
public class JourneyRoute extends BaseEntity {

    @Column(name = "journey_id", nullable = false)
    private UUID journeyId;

    @Column(name = "provider_name", nullable = false, length = 64)
    private String providerName;

    @Column(name = "route_profile", nullable = false, length = 32)
    private String routeProfile;

    @Column(name = "route_geometry_geojson", nullable = false, columnDefinition = "TEXT")
    private String routeGeometryGeoJson;

    @Column(name = "distance_meters", nullable = false)
    private double distanceMeters;

    @Column(name = "duration_seconds", nullable = false)
    private double durationSeconds;

    @Column(name = "raw_safety_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal rawSafetyScore;

    @Column(name = "normalized_time_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal normalizedTimeScore;

    @Column(name = "normalized_distance_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal normalizedDistanceScore;

    @Column(name = "balanced_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal balancedScore;

    @Column(name = "confidence_score", nullable = false, precision = 4, scale = 2)
    private BigDecimal confidenceScore;

    @Column(name = "hazard_warning_required", nullable = false)
    private boolean hazardWarningRequired;

    @Column(name = "hazard_excluded", nullable = false)
    private boolean hazardExcluded;

    @Column(name = "missing_data_indicators", columnDefinition = "TEXT")
    private String missingDataIndicators;

    @Column(name = "selected", nullable = false)
    private boolean selected;

    public UUID getJourneyId() { return journeyId; }
    public void setJourneyId(UUID journeyId) { this.journeyId = journeyId; }
    public String getProviderName() { return providerName; }
    public void setProviderName(String providerName) { this.providerName = providerName; }
    public String getRouteProfile() { return routeProfile; }
    public void setRouteProfile(String routeProfile) { this.routeProfile = routeProfile; }
    public String getRouteGeometryGeoJson() { return routeGeometryGeoJson; }
    public void setRouteGeometryGeoJson(String routeGeometryGeoJson) { this.routeGeometryGeoJson = routeGeometryGeoJson; }
    public double getDistanceMeters() { return distanceMeters; }
    public void setDistanceMeters(double distanceMeters) { this.distanceMeters = distanceMeters; }
    public double getDurationSeconds() { return durationSeconds; }
    public void setDurationSeconds(double durationSeconds) { this.durationSeconds = durationSeconds; }
    public BigDecimal getRawSafetyScore() { return rawSafetyScore; }
    public void setRawSafetyScore(BigDecimal rawSafetyScore) { this.rawSafetyScore = rawSafetyScore; }
    public BigDecimal getNormalizedTimeScore() { return normalizedTimeScore; }
    public void setNormalizedTimeScore(BigDecimal normalizedTimeScore) { this.normalizedTimeScore = normalizedTimeScore; }
    public BigDecimal getNormalizedDistanceScore() { return normalizedDistanceScore; }
    public void setNormalizedDistanceScore(BigDecimal normalizedDistanceScore) { this.normalizedDistanceScore = normalizedDistanceScore; }
    public BigDecimal getBalancedScore() { return balancedScore; }
    public void setBalancedScore(BigDecimal balancedScore) { this.balancedScore = balancedScore; }
    public BigDecimal getConfidenceScore() { return confidenceScore; }
    public void setConfidenceScore(BigDecimal confidenceScore) { this.confidenceScore = confidenceScore; }
    public boolean isHazardWarningRequired() { return hazardWarningRequired; }
    public void setHazardWarningRequired(boolean hazardWarningRequired) { this.hazardWarningRequired = hazardWarningRequired; }
    public boolean isHazardExcluded() { return hazardExcluded; }
    public void setHazardExcluded(boolean hazardExcluded) { this.hazardExcluded = hazardExcluded; }
    public String getMissingDataIndicators() { return missingDataIndicators; }
    public void setMissingDataIndicators(String missingDataIndicators) { this.missingDataIndicators = missingDataIndicators; }
    public boolean isSelected() { return selected; }
    public void setSelected(boolean selected) { this.selected = selected; }
}
