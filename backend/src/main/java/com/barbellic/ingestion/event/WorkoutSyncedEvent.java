package com.barbellic.ingestion.event;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record WorkoutSyncedEvent(
    UUID userId,
    String hevyWorkoutId,
    String title,
    Instant startTime,
    Instant endTime,
    List<SetData> sets
) {
    public record SetData(
        String exerciseTitle,
        int setIndex,
        double weightKg,
        int reps,
        double rpe
    ) {}
}
