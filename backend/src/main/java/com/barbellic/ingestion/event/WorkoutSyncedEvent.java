package com.barbellic.ingestion.event;

import org.jspecify.annotations.Nullable;
import org.springframework.modulith.events.Externalized;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Externalized("hevy.workouts.synced::#{#this.userId().toString()}")
public record WorkoutSyncedEvent(
    UUID userId,
    String hevyWorkoutId,
    String title,
    @Nullable String description,
    Instant startTime,
    @Nullable Instant endTime,
    List<SetData> sets,
    @Nullable Boolean autoGenerateReview
) {
    public WorkoutSyncedEvent(
        UUID userId,
        String hevyWorkoutId,
        String title,
        @Nullable String description,
        Instant startTime,
        @Nullable Instant endTime,
        List<SetData> sets
    ) {
        this(userId, hevyWorkoutId, title, description, startTime, endTime, sets, Boolean.TRUE);
    }

    public WorkoutSyncedEvent(
        UUID userId,
        String hevyWorkoutId,
        String title,
        Instant startTime,
        @Nullable Instant endTime,
        List<SetData> sets
    ) {
        this(userId, hevyWorkoutId, title, null, startTime, endTime, sets, Boolean.TRUE);
    }

    public boolean shouldAutoGenerateReview() {
        return !Boolean.FALSE.equals(autoGenerateReview);
    }

    public record SetData(
        int exerciseIndex,
        String exerciseTitle,
        @Nullable String exerciseTemplateId,
        int setIndex,
        SetType setType,
        @Nullable Double weightKg,
        @Nullable Integer reps,
        @Nullable Double rpe,
        @Nullable Integer durationSeconds,
        @Nullable Double distanceMeters,
        @Nullable String exerciseNotes,
        @Nullable Integer supersetId,
        @Nullable String muscleGroup,
        @Nullable String equipmentCategory,
        @Nullable Integer restSeconds
    ) {
        public SetData(
            int exerciseIndex,
            String exerciseTitle,
            @Nullable String exerciseTemplateId,
            int setIndex,
            SetType setType,
            @Nullable Double weightKg,
            @Nullable Integer reps,
            @Nullable Double rpe,
            @Nullable Integer durationSeconds,
            @Nullable Double distanceMeters
        ) {
            this(exerciseIndex, exerciseTitle, exerciseTemplateId, setIndex, setType, weightKg, reps, rpe, durationSeconds, distanceMeters, null, null, null, null, null);
        }
    }
}
