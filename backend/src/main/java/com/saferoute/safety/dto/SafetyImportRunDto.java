package com.saferoute.safety.dto;

import com.saferoute.safety.entity.SafetyImportRun;

import java.time.OffsetDateTime;
import java.util.UUID;

public record SafetyImportRunDto(
        UUID id,
        String datasetName,
        String importMode,
        Double bboxSouth,
        Double bboxWest,
        Double bboxNorth,
        Double bboxEast,
        String status,
        int totalBlocksScanned,
        int lastProcessedBlock,
        int featuresExtracted,
        int observationsInserted,
        int duplicatesSkipped,
        int batchesCommitted,
        String errorMessage,
        OffsetDateTime startedAt,
        OffsetDateTime completedAt
) {
    public static SafetyImportRunDto fromEntity(SafetyImportRun r) {
        return new SafetyImportRunDto(
                r.getId(),
                r.getDatasetName(),
                r.getImportMode(),
                r.getBboxSouth(),
                r.getBboxWest(),
                r.getBboxNorth(),
                r.getBboxEast(),
                r.getStatus(),
                r.getTotalBlocksScanned(),
                r.getLastProcessedBlock(),
                r.getFeaturesExtracted(),
                r.getObservationsInserted(),
                r.getDuplicatesSkipped(),
                r.getBatchesCommitted(),
                r.getErrorMessage(),
                r.getStartedAt(),
                r.getCompletedAt()
        );
    }
}
