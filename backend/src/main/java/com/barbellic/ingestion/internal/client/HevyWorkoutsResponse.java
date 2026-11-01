package com.barbellic.ingestion.internal.client;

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
        String endTime,
        List<HevySet> sets
    ) {}

    public record HevySet(
        String exerciseTitle,
        int setIndex,
        double weightKg,
        int reps,
        double rpe
    ) {}
}
