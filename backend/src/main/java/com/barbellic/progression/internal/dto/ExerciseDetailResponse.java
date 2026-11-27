package com.barbellic.progression.internal.dto;

import com.barbellic.progression.event.TrendStatus;
import com.barbellic.progression.internal.domain.AnomalyResolution;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ExerciseDetailResponse(
    UUID exerciseId,
    String exerciseTitle,
    boolean unilateral,
    @Nullable Double bestE1rmKg,
    TrendStatus trend,
    @Nullable Double suggestedNextWeightKg,
    @Nullable Instant updatedAt,
    List<ExerciseSessionPoint> sessions,
    List<ExerciseSessionPoint> flaggedSessions
) {
    public record ExerciseSessionPoint(
        UUID workoutId,
        String workoutTitle,
        Instant startedAt,
        @Nullable Double bestE1rmKg,
        @Nullable Double topWeightKg,
        @Nullable Integer topReps,
        double exerciseVolumeKg,
        boolean anomalous,
        @Nullable AnomalyResolution overrideResolution
    ) {}
}
