package com.saferoute.safety.entity;

import com.saferoute.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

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

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false, length = 24)
    private VerificationStatus verificationStatus = VerificationStatus.PENDING;

    @Column(name = "provenance", nullable = false, length = 120)
    private String provenance = "COMMUNITY_SUBMISSION";

    @Column(name = "evidence_note", length = 500)
    private String evidenceNote;

    @Column(name = "evidence_url", length = 500)
    private String evidenceUrl;

    @Column(name = "submitted_by_user_id")
    private UUID submittedByUserId;

    @Column(name = "reviewed_by_user_id")
    private UUID reviewedByUserId;

    @Column(name = "reviewed_at")
    private OffsetDateTime reviewedAt;

    @Column(name = "review_note", length = 500)
    private String reviewNote;

    @Column(name = "source_osm_id", length = 64)
    private String sourceOsmId;

    @Column(name = "dataset_name", length = 120)
    private String datasetName;

    @Column(name = "latitude")
    private Double latitude;

    @Column(name = "longitude")
    private Double longitude;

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
    public VerificationStatus getVerificationStatus() { return verificationStatus; }
    public void setVerificationStatus(VerificationStatus verificationStatus) { this.verificationStatus = verificationStatus; }
    public String getProvenance() { return provenance; }
    public void setProvenance(String provenance) { this.provenance = provenance; }
    public String getEvidenceNote() { return evidenceNote; }
    public void setEvidenceNote(String evidenceNote) { this.evidenceNote = evidenceNote; }
    public String getEvidenceUrl() { return evidenceUrl; }
    public void setEvidenceUrl(String evidenceUrl) { this.evidenceUrl = evidenceUrl; }
    public UUID getSubmittedByUserId() { return submittedByUserId; }
    public void setSubmittedByUserId(UUID submittedByUserId) { this.submittedByUserId = submittedByUserId; }
    public UUID getReviewedByUserId() { return reviewedByUserId; }
    public void setReviewedByUserId(UUID reviewedByUserId) { this.reviewedByUserId = reviewedByUserId; }
    public OffsetDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(OffsetDateTime reviewedAt) { this.reviewedAt = reviewedAt; }
    public String getReviewNote() { return reviewNote; }
    public void setReviewNote(String reviewNote) { this.reviewNote = reviewNote; }
    public String getSourceOsmId() { return sourceOsmId; }
    public void setSourceOsmId(String sourceOsmId) { this.sourceOsmId = sourceOsmId; }
    public String getDatasetName() { return datasetName; }
    public void setDatasetName(String datasetName) { this.datasetName = datasetName; }
    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }
    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }
}
