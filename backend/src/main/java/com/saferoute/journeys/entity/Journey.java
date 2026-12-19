package com.saferoute.journeys.entity;

import com.saferoute.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "journeys")
public class Journey extends BaseEntity {

    @Column(name = "owner_user_id", nullable = false)
    private UUID ownerUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private JourneyStatus status = JourneyStatus.PLANNED;

    @Column(name = "origin_lat", nullable = false)
    private double originLat;

    @Column(name = "origin_lng", nullable = false)
    private double originLng;

    @Column(name = "origin_label", length = 255)
    private String originLabel;

    @Column(name = "destination_lat", nullable = false)
    private double destinationLat;

    @Column(name = "destination_lng", nullable = false)
    private double destinationLng;

    @Column(name = "destination_label", length = 255)
    private String destinationLabel;

    @Column(name = "selected_route_id")
    private UUID selectedRouteId;

    @Column(name = "deviation_count", nullable = false)
    private int deviationCount;

    @Column(name = "deviation_active", nullable = false)
    private boolean deviationActive;

    @Column(name = "last_deviation_alert_at")
    private OffsetDateTime lastDeviationAlertAt;

    @Column(name = "incident_hold", nullable = false)
    private boolean incidentHold;

    @Column(name = "incident_hold_reason", length = 255)
    private String incidentHoldReason;

    @Column(name = "started_at")
    private OffsetDateTime startedAt;

    @Column(name = "ended_at")
    private OffsetDateTime endedAt;

    public UUID getOwnerUserId() { return ownerUserId; }
    public void setOwnerUserId(UUID ownerUserId) { this.ownerUserId = ownerUserId; }
    public JourneyStatus getStatus() { return status; }
    public void setStatus(JourneyStatus status) { this.status = status; }
    public double getOriginLat() { return originLat; }
    public void setOriginLat(double originLat) { this.originLat = originLat; }
    public double getOriginLng() { return originLng; }
    public void setOriginLng(double originLng) { this.originLng = originLng; }
    public String getOriginLabel() { return originLabel; }
    public void setOriginLabel(String originLabel) { this.originLabel = originLabel; }
    public double getDestinationLat() { return destinationLat; }
    public void setDestinationLat(double destinationLat) { this.destinationLat = destinationLat; }
    public double getDestinationLng() { return destinationLng; }
    public void setDestinationLng(double destinationLng) { this.destinationLng = destinationLng; }
    public String getDestinationLabel() { return destinationLabel; }
    public void setDestinationLabel(String destinationLabel) { this.destinationLabel = destinationLabel; }
    public UUID getSelectedRouteId() { return selectedRouteId; }
    public void setSelectedRouteId(UUID selectedRouteId) { this.selectedRouteId = selectedRouteId; }
    public int getDeviationCount() { return deviationCount; }
    public void setDeviationCount(int deviationCount) { this.deviationCount = deviationCount; }
    public boolean isDeviationActive() { return deviationActive; }
    public void setDeviationActive(boolean deviationActive) { this.deviationActive = deviationActive; }
    public OffsetDateTime getLastDeviationAlertAt() { return lastDeviationAlertAt; }
    public void setLastDeviationAlertAt(OffsetDateTime lastDeviationAlertAt) { this.lastDeviationAlertAt = lastDeviationAlertAt; }
    public boolean isIncidentHold() { return incidentHold; }
    public void setIncidentHold(boolean incidentHold) { this.incidentHold = incidentHold; }
    public String getIncidentHoldReason() { return incidentHoldReason; }
    public void setIncidentHoldReason(String incidentHoldReason) { this.incidentHoldReason = incidentHoldReason; }
    public OffsetDateTime getStartedAt() { return startedAt; }
    public void setStartedAt(OffsetDateTime startedAt) { this.startedAt = startedAt; }
    public OffsetDateTime getEndedAt() { return endedAt; }
    public void setEndedAt(OffsetDateTime endedAt) { this.endedAt = endedAt; }
}
