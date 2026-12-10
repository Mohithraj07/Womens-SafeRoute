package com.saferoute.location.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "revocation_watermark")
public class RevocationWatermark {

    @Id
    @Column(name = "id")
    private Integer id = 1;

    @Column(name = "current_event_id", nullable = false)
    private long currentEventId;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now(ZoneOffset.UTC);

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }
    public long getCurrentEventId() { return currentEventId; }
    public void setCurrentEventId(long currentEventId) { this.currentEventId = currentEventId; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
