package com.barbellic.progression.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "workout_anomaly_overrides")
public class WorkoutAnomalyOverride {
    @EmbeddedId
    private WorkoutAnomalyOverrideId id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AnomalyResolution resolution;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected WorkoutAnomalyOverride() {}

    public WorkoutAnomalyOverride(WorkoutAnomalyOverrideId id, AnomalyResolution resolution) {
        this.id = id;
        this.resolution = resolution;
    }

    @PrePersist
    @PreUpdate
    void touchUpdatedAt() { this.updatedAt = Instant.now(); }

    public WorkoutAnomalyOverrideId getId() { return id; }
    public AnomalyResolution getResolution() { return resolution; }
    public void setResolution(AnomalyResolution resolution) { this.resolution = resolution; }
}
