package com.barbellic.progression.internal.domain;

import com.barbellic.ingestion.event.SetType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "workout_sets")
public class WorkoutSet {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "workout_id", nullable = false)
    private Workout workout;

    @Column(name = "exercise_id", nullable = false)
    private UUID exerciseId;

    @Column(name = "exercise_index", nullable = false)
    private int exerciseIndex;

    @Column(name = "set_index", nullable = false)
    private int setIndex;

    @Enumerated(EnumType.STRING)
    @Column(name = "set_type", nullable = false)
    private SetType setType;

    @Column(name = "weight_kg", precision = 7, scale = 2)
    private BigDecimal weightKg;

    private Integer reps;

    @Column(precision = 3, scale = 1)
    private BigDecimal rpe;

    @Column(name = "duration_sec")
    private Integer durationSec;

    @Column(name = "distance_m", precision = 9, scale = 2)
    private BigDecimal distanceMeters;

    @Column(name = "calculated_e1rm", precision = 7, scale = 2)
    private BigDecimal calculatedE1rm;

    @Column(name = "is_anomaly", nullable = false)
    private boolean anomaly = false;

    @Column(name = "exercise_notes", columnDefinition = "TEXT")
    private String exerciseNotes;

    @Column(name = "superset_id")
    private Integer supersetId;

    @Column(name = "rest_seconds")
    private Integer restSeconds;

    protected WorkoutSet() {}

    public WorkoutSet(
        Workout workout,
        UUID exerciseId,
        int exerciseIndex,
        int setIndex,
        SetType setType,
        BigDecimal weightKg,
        Integer reps,
        BigDecimal rpe,
        Integer durationSec,
        BigDecimal distanceMeters,
        BigDecimal calculatedE1rm,
        boolean anomaly
    ) {
        this(workout, exerciseId, exerciseIndex, setIndex, setType, weightKg, reps, rpe, durationSec, distanceMeters, calculatedE1rm, anomaly, null, null, null);
    }

    public WorkoutSet(
        Workout workout,
        UUID exerciseId,
        int exerciseIndex,
        int setIndex,
        SetType setType,
        BigDecimal weightKg,
        Integer reps,
        BigDecimal rpe,
        Integer durationSec,
        BigDecimal distanceMeters,
        BigDecimal calculatedE1rm,
        boolean anomaly,
        String exerciseNotes,
        Integer supersetId,
        Integer restSeconds
    ) {
        this.workout = workout;
        this.exerciseId = exerciseId;
        this.exerciseIndex = exerciseIndex;
        this.setIndex = setIndex;
        this.setType = setType;
        this.weightKg = weightKg;
        this.reps = reps;
        this.rpe = rpe;
        this.durationSec = durationSec;
        this.distanceMeters = distanceMeters;
        this.calculatedE1rm = calculatedE1rm;
        this.anomaly = anomaly;
        this.exerciseNotes = exerciseNotes;
        this.supersetId = supersetId;
        this.restSeconds = restSeconds;
    }

    public UUID getId() { return id; }
    public Workout getWorkout() { return workout; }
    public UUID getExerciseId() { return exerciseId; }
    public int getExerciseIndex() { return exerciseIndex; }
    public int getSetIndex() { return setIndex; }
    public SetType getSetType() { return setType; }
    public BigDecimal getWeightKg() { return weightKg; }
    public Integer getReps() { return reps; }
    public BigDecimal getRpe() { return rpe; }
    public Integer getDurationSec() { return durationSec; }
    public BigDecimal getDistanceMeters() { return distanceMeters; }
    public BigDecimal getCalculatedE1rm() { return calculatedE1rm; }
    public void setCalculatedE1rm(BigDecimal calculatedE1rm) { this.calculatedE1rm = calculatedE1rm; }
    public boolean isAnomaly() { return anomaly; }
    public void setAnomaly(boolean anomaly) { this.anomaly = anomaly; }
    public String getExerciseNotes() { return exerciseNotes; }
    public Integer getSupersetId() { return supersetId; }
    public Integer getRestSeconds() { return restSeconds; }
}