package com.barbellic.progression.event;

import com.barbellic.ingestion.event.SetType;
import org.jspecify.annotations.Nullable;
import org.springframework.modulith.events.Externalized;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Externalized("hevy.workouts.analyzed::#{#this.userId().toString()}")
public record WorkoutAnalyzedEvent(
    UUID userId,
    UUID workoutId,
    String hevyWorkoutId,
    @Nullable String workoutTitle,
    @Nullable String workoutDescription,
    @Nullable Instant workoutStartedAt,
    @Nullable Instant workoutEndedAt,
    double totalVolumeKg,
    AcwrZone acwrZone,
    double acwrRatio,
    double acwrAcuteLoadKg,
    double acwrChronicWeeklyLoadKg,
    List<ExerciseInsight> exercises,
    List<AnomalyFlag> anomalies,
    List<PerformedExercise> performedExercises,
    List<RecentSession> recentSessions,
    @Nullable BodySnapshot latestBodyMeasurement,
    @Nullable Boolean autoGenerateReview
) {
    public WorkoutAnalyzedEvent(
        UUID userId,
        UUID workoutId,
        String hevyWorkoutId,
        @Nullable String workoutTitle,
        @Nullable String workoutDescription,
        @Nullable Instant workoutStartedAt,
        @Nullable Instant workoutEndedAt,
        double totalVolumeKg,
        AcwrZone acwrZone,
        double acwrRatio,
        double acwrAcuteLoadKg,
        double acwrChronicWeeklyLoadKg,
        List<ExerciseInsight> exercises,
        List<AnomalyFlag> anomalies,
        List<PerformedExercise> performedExercises,
        List<RecentSession> recentSessions,
        @Nullable BodySnapshot latestBodyMeasurement
    ) {
        this(
            userId, workoutId, hevyWorkoutId,
            workoutTitle, workoutDescription, workoutStartedAt, workoutEndedAt,
            totalVolumeKg, acwrZone, acwrRatio, acwrAcuteLoadKg, acwrChronicWeeklyLoadKg,
            exercises, anomalies, performedExercises, recentSessions, latestBodyMeasurement,
            Boolean.TRUE
        );
    }

    public WorkoutAnalyzedEvent(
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
        this(
            userId, workoutId, hevyWorkoutId,
            null, null, workoutStartedAt, null,
            totalVolumeKg, acwrZone, acwrRatio, 0.0, 0.0,
            exercises, anomalies, List.of(), List.of(), null,
            Boolean.TRUE
        );
    }

    public boolean shouldAutoGenerateReview() {
        return !Boolean.FALSE.equals(autoGenerateReview);
    }

    public record ExerciseInsight(
        UUID exerciseId,
        String exerciseTitle,
        @Nullable Double bestE1rmKg,
        TrendStatus trend,
        @Nullable Double suggestedNextWeightKg,
        boolean newPersonalRecord
    ) {}

    public record AnomalyFlag(
        UUID exerciseId,
        int exerciseIndex,
        String exerciseTitle,
        double calculatedE1rm,
        double baselineMedianE1rm,
        double deviationPct
    ) {}

    public record PerformedExercise(
        int exerciseIndex,
        UUID exerciseId,
        String exerciseTitle,
        @Nullable String muscleGroup,
        @Nullable String equipmentCategory,
        @Nullable Integer supersetId,
        @Nullable String exerciseNotes,
        @Nullable Integer restSeconds,
        double cleanVolumeKg,
        @Nullable Double sessionBestE1rmKg,
        @Nullable String previousSessionSummary,
        List<PerformedSet> sets
    ) {}

    public record PerformedSet(
        int setIndex,
        SetType setType,
        @Nullable Double weightKg,
        @Nullable Integer reps,
        @Nullable Double rpe,
        @Nullable Integer durationSec,
        @Nullable Double distanceMeters,
        @Nullable Double calculatedE1rm,
        boolean anomalous
    ) {}

    public record RecentSession(
        Instant startedAt,
        String title,
        @Nullable Integer durationMinutes,
        double totalVolumeKg,
        int totalSets,
        boolean hasAnomalies
    ) {}

    public record BodySnapshot(
        Instant takenAt,
        @Nullable Double weightKg,
        @Nullable Double bodyFatPct
    ) {}
}
