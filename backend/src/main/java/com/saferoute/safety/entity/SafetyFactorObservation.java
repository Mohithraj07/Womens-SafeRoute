package com.saferoute.safety.entity;

import com.saferoute.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;

@Entity
@Table(name = "safety_factor_observations")
public class SafetyFactorObservation extends BaseEntity {

    @Column(name = "segment_geohash", nullable = false, length = 32)
    private String segmentGeohash;

    @Column(name = "area_name", length = 150)
    private String areaName;

    @Column(name = "lighting_score")
    private Double lightingScore;

    @Column(name = "cctv_score")
    private Double cctvScore;

    @Column(name = "police_verified", nullable = false)
    private boolean policeVerified;

    @Column(name = "police_operational_24x7", nullable = false)
    private boolean policeOperational24x7;

    @Column(name = "police_public_accessible", nullable = false)
    private boolean policePublicAccessible;

    @Column(name = "police_distance_meters")
    private Double policeDistanceMeters;

    @Column(name = "hospital_verified", nullable = false)
    private boolean hospitalVerified;

    @Column(name = "hospital_operational_24x7", nullable = false)
    private boolean hospitalOperational24x7;

    @Column(name = "hospital_public_accessible", nullable = false)
    private boolean hospitalPublicAccessible;

    @Column(name = "hospital_distance_meters")
    private Double hospitalDistanceMeters;

    @Column(name = "public_activity_score")
    private Double publicActivityScore;

    @Column(name = "serious_hazard", nullable = false)
    private boolean seriousHazard;

    @Column(name = "hazard_description", length = 500)
    private String hazardDescription;

    @Column(name = "observed_at", nullable = false)
    private OffsetDateTime observedAt;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "source_type", nullable = false, length = 32)
    private String sourceType = "OSM_VERIFIED";

    public String getSegmentGeohash() { return segmentGeohash; }
    public void setSegmentGeohash(String segmentGeohash) { this.segmentGeohash = segmentGeohash; }
    public String getAreaName() { return areaName; }
    public void setAreaName(String areaName) { this.areaName = areaName; }
    public Double getLightingScore() { return lightingScore; }
    public void setLightingScore(Double lightingScore) { this.lightingScore = lightingScore; }
    public Double getCctvScore() { return cctvScore; }
    public void setCctvScore(Double cctvScore) { this.cctvScore = cctvScore; }
    public boolean isPoliceVerified() { return policeVerified; }
    public void setPoliceVerified(boolean policeVerified) { this.policeVerified = policeVerified; }
    public boolean isPoliceOperational24x7() { return policeOperational24x7; }
    public void setPoliceOperational24x7(boolean policeOperational24x7) { this.policeOperational24x7 = policeOperational24x7; }
    public boolean isPolicePublicAccessible() { return policePublicAccessible; }
    public void setPolicePublicAccessible(boolean policePublicAccessible) { this.policePublicAccessible = policePublicAccessible; }
    public Double getPoliceDistanceMeters() { return policeDistanceMeters; }
    public void setPoliceDistanceMeters(Double policeDistanceMeters) { this.policeDistanceMeters = policeDistanceMeters; }
    public boolean isHospitalVerified() { return hospitalVerified; }
    public void setHospitalVerified(boolean hospitalVerified) { this.hospitalVerified = hospitalVerified; }
    public boolean isHospitalOperational24x7() { return hospitalOperational24x7; }
    public void setHospitalOperational24x7(boolean hospitalOperational24x7) { this.hospitalOperational24x7 = hospitalOperational24x7; }
    public boolean isHospitalPublicAccessible() { return hospitalPublicAccessible; }
    public void setHospitalPublicAccessible(boolean hospitalPublicAccessible) { this.hospitalPublicAccessible = hospitalPublicAccessible; }
    public Double getHospitalDistanceMeters() { return hospitalDistanceMeters; }
    public void setHospitalDistanceMeters(Double hospitalDistanceMeters) { this.hospitalDistanceMeters = hospitalDistanceMeters; }
    public Double getPublicActivityScore() { return publicActivityScore; }
    public void setPublicActivityScore(Double publicActivityScore) { this.publicActivityScore = publicActivityScore; }
    public boolean isSeriousHazard() { return seriousHazard; }
    public void setSeriousHazard(boolean seriousHazard) { this.seriousHazard = seriousHazard; }
    public String getHazardDescription() { return hazardDescription; }
    public void setHazardDescription(String hazardDescription) { this.hazardDescription = hazardDescription; }
    public OffsetDateTime getObservedAt() { return observedAt; }
    public void setObservedAt(OffsetDateTime observedAt) { this.observedAt = observedAt; }
    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(OffsetDateTime expiresAt) { this.expiresAt = expiresAt; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String sourceType) { this.sourceType = sourceType; }
}
