package com.barbellic.ingestion.internal.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record HevyWebWorkoutsResponse(
    List<HevyWebWorkout> workouts
) {
    public static HevyWebWorkoutsResponse empty() {
        return new HevyWebWorkoutsResponse(List.of());
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record HevyWebWorkout(
        String id,
        String name,
        @JsonProperty("start_time") Long startTime,
        @JsonProperty("end_time") Long endTime,
        List<HevyWebExercise> exercises
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record HevyWebExercise(
        String id,
        String title,
        List<HevyWebSet> sets
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record HevyWebSet(
        int index,
        @JsonProperty("weight_kg") Double weightKg,
        Integer reps,
        Double rpe
    ) {}
}
