package com.barbellic.ingestion.internal.client;

import com.barbellic.ingestion.event.SetType;
import org.jspecify.annotations.Nullable;

import java.util.List;

public record HevyWorkoutsResponse(
    int page,
    int pageCount,
    List<HevyWorkout> workouts
) {
    public static HevyWorkoutsResponse empty() {
        return new HevyWorkoutsResponse(0, 0, List.of());
    }

    public record HevyWorkout(
        String id,
        String title,
        String startTime,
        @Nullable String endTime,
        List<HevySet> sets
    ) {}

    public record HevySet(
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
        public HevySet(String exerciseTitle, int setIndex, @Nullable Double weightKg, @Nullable Integer reps, @Nullable Double rpe) {
            this(0, exerciseTitle, null, setIndex, SetType.NORMAL, weightKg, reps, rpe, null, null);
        }
    }
}
