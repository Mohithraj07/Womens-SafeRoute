package com.saferoute.location.service;

import com.saferoute.incidents.repository.IncidentEvidenceHoldRepository;
import com.saferoute.location.repository.LocationUpdateRepository;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Scheduled, ShedLock-coordinated, bounded-batch GPS retention purge service.
 * Approved default: 24 hours after journey completion.
 */
@Service
public class GpsRetentionService {

    private static final Logger log = LoggerFactory.getLogger(GpsRetentionService.class);

    private final LocationUpdateRepository locationUpdateRepository;
    private final IncidentEvidenceHoldRepository incidentEvidenceHoldRepository;
    private final long rawGpsRetentionHours;
    private final int cleanupBatchSize;
    private final long deadManAlertHours;
    private final AtomicLong totalPurgedCount = new AtomicLong(0);
    private final AtomicLong consecutiveFailures = new AtomicLong(0);

    @Autowired
    public GpsRetentionService(
            LocationUpdateRepository locationUpdateRepository,
            IncidentEvidenceHoldRepository incidentEvidenceHoldRepository,
            @Value("${saferoute.retention.raw-gps-hours:24}") long rawGpsRetentionHours,
            @Value("${saferoute.retention.cleanup-batch-size:1000}") int cleanupBatchSize,
            @Value("${saferoute.retention.dead-man-alert-hours:26}") long deadManAlertHours) {
        if (rawGpsRetentionHours <= 0) {
            throw new IllegalStateException("saferoute.retention.raw-gps-hours must be positive");
        }
        this.locationUpdateRepository = locationUpdateRepository;
        this.incidentEvidenceHoldRepository = incidentEvidenceHoldRepository;
        this.rawGpsRetentionHours = rawGpsRetentionHours;
        this.cleanupBatchSize = Math.max(1, Math.min(cleanupBatchSize, 5000));
        this.deadManAlertHours = deadManAlertHours;
    }

    @Scheduled(cron = "${saferoute.retention.cleanup-cron:0 */15 * * * *}")
    @SchedulerLock(name = "gpsRetentionPurgeJob", lockAtLeastFor = "PT30S", lockAtMostFor = "PT4M")
    @Transactional
    public void runScheduledPurge() {
        purgeExpiredLocations();
    }

    @Transactional
    public int purgeExpiredLocations() {
        try {
            OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
            int releasedHolds = incidentEvidenceHoldRepository.releaseExpiredHolds(now);
            if (releasedHolds > 0) {
                incidentEvidenceHoldRepository.clearExpiredJourneyHolds(now);
                incidentEvidenceHoldRepository.clearExpiredLocationHolds(now);
                log.info("Released {} expired incident evidence holds", releasedHolds);
            }
            OffsetDateTime cutoff = now.minusHours(rawGpsRetentionHours);
            int deleted = locationUpdateRepository.deleteExpiredBatch(cutoff, cleanupBatchSize);
            totalPurgedCount.addAndGet(deleted);
            consecutiveFailures.set(0);

            if (deleted > 0) {
                log.info("GPS retention purge removed {} expired location records", deleted);
            }
            checkDeadManAlert(now);
            return deleted;
        } catch (Exception ex) {
            long failures = consecutiveFailures.incrementAndGet();
            log.error("GPS retention purge failed (consecutiveFailures={}): {}", failures, ex.getMessage());
            throw ex;
        }
    }

    public boolean isCleanupStalled(OffsetDateTime now) {
        Optional<OffsetDateTime> oldest = locationUpdateRepository.findOldestPurgeableJourneyEndedAt();
        return oldest.map(endedAt -> endedAt.isBefore(now.minusHours(deadManAlertHours))).orElse(false);
    }

    private void checkDeadManAlert(OffsetDateTime now) {
        if (isCleanupStalled(now)) {
            log.error("ALERT: GPS retention dead-man threshold ({}h) exceeded; expired records remain unpurged",
                    deadManAlertHours);
        }
    }

    public long getRawGpsRetentionHours() {
        return rawGpsRetentionHours;
    }

    public int getCleanupBatchSize() {
        return cleanupBatchSize;
    }

    public long getTotalPurgedCount() {
        return totalPurgedCount.get();
    }

    public long getConsecutiveFailures() {
        return consecutiveFailures.get();
    }
}
