package com.barbellic.progression.internal.dto;

import com.barbellic.ingestion.event.SetType;
import com.barbellic.progression.event.TrendStatus;
import com.barbellic.progression.internal.domain.AnomalyResolution;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record WorkoutDetailResponse(
    UUID workoutId,
    String hevyWorkoutId,
    String title,
    @Nullable String description,
    Instant startedAt,
    @Nullable Instant endedAt,
    double totalVolumeKg,
    boolean hasAnomalies,
    List<WorkoutExerciseDetail> exercises
) {
    public record WorkoutExerciseDetail(
        UUID exerciseId,
        String exerciseTitle,
        int exerciseIndex,
        @Nullable String muscleGroup,
        @Nullable String equipmentCategory,
        @Nullable String exerciseNotes,
        @Nullable Integer supersetId,
        @Nullable Integer restSeconds,
        boolean hasAnomalies,
        @Nullable AnomalyResolution overrideResolution,
        @Nullable Double suggestedNextWeightKg,
        @Nullable TrendStatus trend,
        boolean unilateral,
        List<WorkoutSetDetail> sets
    ) {}

    public record WorkoutSetDetail(
        UUID setId,
        UUID exerciseId,
        String exerciseTitle,
        int exerciseIndex,
        int setIndex,
        SetType setType,
        @Nullable Double weightKg,
        @Nullable Integer reps,
        @Nullable Double rpe,
        @Nullable Integer durationSec,
        @Nullable Double distanceMeters,
        @Nullable Double calculatedE1rm,
        boolean isAnomaly
    ) {}
}
