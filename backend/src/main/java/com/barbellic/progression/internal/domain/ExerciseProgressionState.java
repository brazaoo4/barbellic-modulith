package com.barbellic.progression.internal.domain;

import com.barbellic.progression.event.TrendStatus;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "exercise_progression_states")
public class ExerciseProgressionState {
    @EmbeddedId
    private ExerciseProgressionStateId id;

    @Column(name = "best_e1rm_kg")
    private BigDecimal bestE1rmKg;

    @Enumerated(EnumType.STRING)
    @Column(name = "trend_status", nullable = false)
    private TrendStatus trendStatus;

    @Column(name = "suggested_next_weight_kg")
    private BigDecimal suggestedNextWeightKg;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ExerciseProgressionState() {}

    public ExerciseProgressionState(
        ExerciseProgressionStateId id,
        BigDecimal bestE1rmKg,
        TrendStatus trendStatus,
        BigDecimal suggestedNextWeightKg
    ) {
        this.id = id;
        this.bestE1rmKg = bestE1rmKg;
        this.trendStatus = trendStatus;
        this.suggestedNextWeightKg = suggestedNextWeightKg;
    }

    @PrePersist
    @PreUpdate
    void touchUpdatedAt() { this.updatedAt = Instant.now(); }

    public ExerciseProgressionStateId getId() {
        return id;
    }

    public BigDecimal getBestE1rmKg() {
        return bestE1rmKg;
    }

    public void setBestE1rmKg(BigDecimal bestE1rmKg) {
        this.bestE1rmKg = bestE1rmKg;
    }

    public TrendStatus getTrendStatus() {
        return trendStatus;
    }

    public void setTrendStatus(TrendStatus trendStatus) {
        this.trendStatus = trendStatus;
    }

    public BigDecimal getSuggestedNextWeightKg() {
        return suggestedNextWeightKg;
    }

    public void setSuggestedNextWeightKg(BigDecimal suggestedNextWeightKg) {
        this.suggestedNextWeightKg = suggestedNextWeightKg;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
