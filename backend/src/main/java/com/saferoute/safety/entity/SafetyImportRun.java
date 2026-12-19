package com.saferoute.safety.entity;

import com.saferoute.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "safety_import_runs")
public class SafetyImportRun extends BaseEntity {

    @Column(name = "initiated_by_user_id", nullable = false)
    private UUID initiatedByUserId;

    @Column(name = "dataset_name", nullable = false, length = 120)
    private String datasetName;

    @Column(name = "import_mode", nullable = false, length = 24)
    private String importMode;

    @Column(name = "bbox_south")
    private Double bboxSouth;

    @Column(name = "bbox_west")
    private Double bboxWest;

    @Column(name = "bbox_north")
    private Double bboxNorth;

    @Column(name = "bbox_east")
    private Double bboxEast;

    @Column(name = "status", nullable = false, length = 24)
    private String status;

    @Column(name = "total_blocks_scanned", nullable = false)
    private int totalBlocksScanned;

    @Column(name = "last_processed_block", nullable = false)
    private int lastProcessedBlock;

    @Column(name = "features_extracted", nullable = false)
    private int featuresExtracted;

    @Column(name = "observations_inserted", nullable = false)
    private int observationsInserted;

    @Column(name = "duplicates_skipped", nullable = false)
    private int duplicatesSkipped;

    @Column(name = "batches_committed", nullable = false)
    private int batchesCommitted;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "started_at", nullable = false)
    private OffsetDateTime startedAt;

    @Column(name = "completed_at")
    private OffsetDateTime completedAt;

    public UUID getInitiatedByUserId() { return initiatedByUserId; }
    public void setInitiatedByUserId(UUID initiatedByUserId) { this.initiatedByUserId = initiatedByUserId; }
    public String getDatasetName() { return datasetName; }
    public void setDatasetName(String datasetName) { this.datasetName = datasetName; }
    public String getImportMode() { return importMode; }
    public void setImportMode(String importMode) { this.importMode = importMode; }
    public Double getBboxSouth() { return bboxSouth; }
    public void setBboxSouth(Double bboxSouth) { this.bboxSouth = bboxSouth; }
    public Double getBboxWest() { return bboxWest; }
    public void setBboxWest(Double bboxWest) { this.bboxWest = bboxWest; }
    public Double getBboxNorth() { return bboxNorth; }
    public void setBboxNorth(Double bboxNorth) { this.bboxNorth = bboxNorth; }
    public Double getBboxEast() { return bboxEast; }
    public void setBboxEast(Double bboxEast) { this.bboxEast = bboxEast; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public int getTotalBlocksScanned() { return totalBlocksScanned; }
    public void setTotalBlocksScanned(int totalBlocksScanned) { this.totalBlocksScanned = totalBlocksScanned; }
    public int getLastProcessedBlock() { return lastProcessedBlock; }
    public void setLastProcessedBlock(int lastProcessedBlock) { this.lastProcessedBlock = lastProcessedBlock; }
    public int getFeaturesExtracted() { return featuresExtracted; }
    public void setFeaturesExtracted(int featuresExtracted) { this.featuresExtracted = featuresExtracted; }
    public int getObservationsInserted() { return observationsInserted; }
    public void setObservationsInserted(int observationsInserted) { this.observationsInserted = observationsInserted; }
    public int getDuplicatesSkipped() { return duplicatesSkipped; }
    public void setDuplicatesSkipped(int duplicatesSkipped) { this.duplicatesSkipped = duplicatesSkipped; }
    public int getBatchesCommitted() { return batchesCommitted; }
    public void setBatchesCommitted(int batchesCommitted) { this.batchesCommitted = batchesCommitted; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public OffsetDateTime getStartedAt() { return startedAt; }
    public void setStartedAt(OffsetDateTime startedAt) { this.startedAt = startedAt; }
    public OffsetDateTime getCompletedAt() { return completedAt; }
    public void setCompletedAt(OffsetDateTime completedAt) { this.completedAt = completedAt; }
}
