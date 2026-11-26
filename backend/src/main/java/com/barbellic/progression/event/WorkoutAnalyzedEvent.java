package com.barbellic.progression.event;

import org.jspecify.annotations.Nullable;
import org.springframework.modulith.events.Externalized;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Externalized("hevy.workouts.analyzed::#{#this.userId().toString()}")
public record WorkoutAnalyzedEvent (
    UUID userId,
    UUID workoutId,
    String hevyWorkoutId,
    @Nullable Instant workoutStartedAt,
    double totalVolumeKg,
    AcwrZone acwrZone,
    double acwrRatio,
    List<ExerciseInsight> exercises,
    List<AnomalyFlag> anomalies
) {
    public record ExerciseInsight (
        UUID exerciseId,
        String exerciseTitle,
        @Nullable Double bestE1rmKg,
        TrendStatus trend,
        @Nullable Double suggestedNextWeightKg,
        boolean newPersonalRecord
    ) {}

    public record AnomalyFlag (
        UUID exerciseId,
        int exerciseIndex,
        String exerciseTitle,
        double calculatedE1rm,
        double baselineMedianE1rm,
        double deviationPct
    ) {}
}
