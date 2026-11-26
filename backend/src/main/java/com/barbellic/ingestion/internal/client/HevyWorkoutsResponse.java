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
        @Nullable String description,
        String startTime,
        @Nullable String endTime,
        List<HevySet> sets
    ) {
        public HevyWorkout(String id, String title, String startTime, @Nullable String endTime, List<HevySet> sets) {
            this(id, title, null, startTime, endTime, sets);
        }
    }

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
        @Nullable Double distanceMeters,
        @Nullable String exerciseNotes,
        @Nullable Integer supersetId,
        @Nullable String muscleGroup,
        @Nullable String equipmentCategory,
        @Nullable Integer restSeconds
    ) {
        public HevySet(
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

        public HevySet(String exerciseTitle, int setIndex, @Nullable Double weightKg, @Nullable Integer reps, @Nullable Double rpe) {
            this(0, exerciseTitle, null, setIndex, SetType.NORMAL, weightKg, reps, rpe, null, null);
        }
    }
}
