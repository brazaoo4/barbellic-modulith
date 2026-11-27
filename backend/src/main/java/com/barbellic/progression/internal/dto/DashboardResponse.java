package com.barbellic.progression.internal.dto;

import com.barbellic.progression.event.TrendStatus;
import com.barbellic.progression.internal.domain.math.AcwrResult;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record DashboardResponse(
    double totalVolumeLast30DaysKg,
    int workoutsCompletedLast30Days,
    AcwrResult acwr,
    List<ExerciseProgressionSummary> trackedExercises,
    List<RecentWorkoutSummary> recentWorkouts
) {
    public record ExerciseProgressionSummary(
        UUID exerciseId,
        String exerciseTitle,
        @Nullable Double bestE1rmKg,
        TrendStatus trend,
        @Nullable Double suggestedNextWeightKg,
        @Nullable Double lastTopWeightKg,
        @Nullable Integer lastTopReps,
        boolean unilateral,
        Instant updatedAt
    ) {}

    public record RecentWorkoutSummary(
        UUID workoutId,
        String title,
        Instant startedAt,
        double volumeKg,
        int totalSets,
        boolean hasAnomalies
    ) {}
}
