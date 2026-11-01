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
    Instant startTime,
    @Nullable Instant endTime,
    List<SetData> sets
) {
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
        @Nullable Double distanceMeters
    ) {}
}
