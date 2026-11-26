package com.barbellic.progression.internal.domain;

import com.barbellic.ingestion.event.SetType;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "workouts")
public class Workout {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "hevy_workout_id", nullable = false)
    private String hevyWorkoutId;

    @Column(nullable = false)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "total_volume_kg", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalVolumeKg = BigDecimal.ZERO;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "workout", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("exerciseIndex ASC, setIndex ASC")
    private List<WorkoutSet> sets = new ArrayList<>();

    protected Workout() {}

    public Workout(UUID userId, String hevyWorkoutId, String title, Instant startedAt, Instant endedAt) {
        this.userId = userId;
        this.hevyWorkoutId = hevyWorkoutId;
        this.title = title;
        this.startedAt = startedAt;
        this.endedAt = endedAt;
    }

    @PrePersist
    @PreUpdate
    void touchUpdatedAt() {
        this.updatedAt = Instant.now();
    }

    public void applyMetadata(String title, Instant startedAt, Instant endedAt) {
        applyMetadata(title, this.description, startedAt, endedAt);
    }

    public void applyMetadata(String title, String description, Instant startedAt, Instant endedAt) {
        this.title = title;
        this.description = description;
        this.startedAt = startedAt;
        this.endedAt = endedAt;
    }

    /**
     * Recomputes total working volume excluding warmup sets and flagged anomalies.
     */
    public BigDecimal recalculateCleanVolumeKg() {
        BigDecimal total = BigDecimal.ZERO;
        for (WorkoutSet set : sets) {
            if (set.getSetType() != SetType.WARMUP
                && !set.isAnomaly()
                && set.getWeightKg() != null
                && set.getReps() != null) {
                total = total.add(set.getWeightKg().multiply(BigDecimal.valueOf(set.getReps())));
            }
        }
        this.totalVolumeKg = total;
        return total;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getHevyWorkoutId() { return hevyWorkoutId; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getEndedAt() { return endedAt; }
    public BigDecimal getTotalVolumeKg() { return totalVolumeKg; }
    public void setTotalVolumeKg(BigDecimal totalVolumeKg) { this.totalVolumeKg = totalVolumeKg; }
    public Instant getUpdatedAt() { return updatedAt; }
    public List<WorkoutSet> getSets() { return sets; }
}