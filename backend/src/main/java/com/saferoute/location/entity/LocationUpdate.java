package com.saferoute.location.entity;

import com.saferoute.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "location_updates")
public class LocationUpdate extends BaseEntity {

    @Column(name = "journey_id", nullable = false)
    private UUID journeyId;

    @Column(name = "owner_user_id", nullable = false)
    private UUID ownerUserId;

    @Column(name = "latitude", nullable = false)
    private double latitude;

    @Column(name = "longitude", nullable = false)
    private double longitude;

    @Column(name = "accuracy_meters", nullable = false)
    private double accuracyMeters;

    @Column(name = "speed_mps")
    private Double speedMps;

    @Column(name = "recorded_at", nullable = false)
    private OffsetDateTime recordedAt;

    @Column(name = "received_at", nullable = false)
    private OffsetDateTime receivedAt;

    @Column(name = "qualifying_for_deviation", nullable = false)
    private boolean qualifyingForDeviation;

    @Column(name = "distance_from_route_meters")
    private Double distanceFromRouteMeters;

    @Column(name = "incident_hold", nullable = false)
    private boolean incidentHold;

    public UUID getJourneyId() { return journeyId; }
    public void setJourneyId(UUID journeyId) { this.journeyId = journeyId; }
    public UUID getOwnerUserId() { return ownerUserId; }
    public void setOwnerUserId(UUID ownerUserId) { this.ownerUserId = ownerUserId; }
    public double getLatitude() { return latitude; }
    public void setLatitude(double latitude) { this.latitude = latitude; }
    public double getLongitude() { return longitude; }
    public void setLongitude(double longitude) { this.longitude = longitude; }
    public double getAccuracyMeters() { return accuracyMeters; }
    public void setAccuracyMeters(double accuracyMeters) { this.accuracyMeters = accuracyMeters; }
    public Double getSpeedMps() { return speedMps; }
    public void setSpeedMps(Double speedMps) { this.speedMps = speedMps; }
    public OffsetDateTime getRecordedAt() { return recordedAt; }
    public void setRecordedAt(OffsetDateTime recordedAt) { this.recordedAt = recordedAt; }
    public OffsetDateTime getReceivedAt() { return receivedAt; }
    public void setReceivedAt(OffsetDateTime receivedAt) { this.receivedAt = receivedAt; }
    public boolean isQualifyingForDeviation() { return qualifyingForDeviation; }
    public void setQualifyingForDeviation(boolean qualifyingForDeviation) { this.qualifyingForDeviation = qualifyingForDeviation; }
    public Double getDistanceFromRouteMeters() { return distanceFromRouteMeters; }
    public void setDistanceFromRouteMeters(Double distanceFromRouteMeters) { this.distanceFromRouteMeters = distanceFromRouteMeters; }
    public boolean isIncidentHold() { return incidentHold; }
    public void setIncidentHold(boolean incidentHold) { this.incidentHold = incidentHold; }
}
