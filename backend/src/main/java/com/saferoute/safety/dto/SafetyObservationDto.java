package com.saferoute.safety.dto;

import com.saferoute.safety.entity.SafetyFactorObservation;
import com.saferoute.safety.entity.VerificationStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record SafetyObservationDto(
        UUID id,
        String segmentGeohash,
        String areaName,
        Double lightingScore,
        Double cctvScore,
        boolean policeVerified,
        boolean policeOperational24x7,
        boolean policePublicAccessible,
        Double policeDistanceMeters,
        boolean hospitalVerified,
        boolean hospitalOperational24x7,
        boolean hospitalPublicAccessible,
        Double hospitalDistanceMeters,
        Double publicActivityScore,
        boolean seriousHazard,
        String hazardDescription,
        OffsetDateTime observedAt,
        OffsetDateTime expiresAt,
        String sourceType,
        VerificationStatus verificationStatus,
        String provenance,
        String evidenceNote,
        String evidenceUrl,
        UUID submittedByUserId,
        UUID reviewedByUserId,
        OffsetDateTime reviewedAt,
        String reviewNote,
        String sourceOsmId,
        String datasetName,
        Double latitude,
        Double longitude,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public static SafetyObservationDto fromEntity(SafetyFactorObservation obs) {
        return new SafetyObservationDto(
                obs.getId(),
                obs.getSegmentGeohash(),
                obs.getAreaName(),
                obs.getLightingScore(),
                obs.getCctvScore(),
                obs.isPoliceVerified(),
                obs.isPoliceOperational24x7(),
                obs.isPolicePublicAccessible(),
                obs.getPoliceDistanceMeters(),
                obs.isHospitalVerified(),
                obs.isHospitalOperational24x7(),
                obs.isHospitalPublicAccessible(),
                obs.getHospitalDistanceMeters(),
                obs.getPublicActivityScore(),
                obs.isSeriousHazard(),
                obs.getHazardDescription(),
                obs.getObservedAt(),
                obs.getExpiresAt(),
                obs.getSourceType(),
                obs.getVerificationStatus(),
                obs.getProvenance(),
                obs.getEvidenceNote(),
                obs.getEvidenceUrl(),
                obs.getSubmittedByUserId(),
                obs.getReviewedByUserId(),
                obs.getReviewedAt(),
                obs.getReviewNote(),
                obs.getSourceOsmId(),
                obs.getDatasetName(),
                obs.getLatitude(),
                obs.getLongitude(),
                obs.getCreatedAt(),
                obs.getUpdatedAt()
        );
    }
}
