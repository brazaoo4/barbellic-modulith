package com.barbellic.ingestion.internal.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record HevyProWorkoutsResponse(
    int page,
    @JsonProperty("page_count") int pageCount,
    List<ProWorkout> workouts
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ProWorkout(
        String id,
        String title,
        @JsonProperty("start_time") String startTime,
        @JsonProperty("end_time") String endTime,
        @JsonProperty("updated_at") String updatedAt,
        List<ProExercise> exercises
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ProExercise(
        int index,
        String title,
        @JsonProperty("exercise_template_id") String exerciseTemplateId,
        List<ProSet> sets
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ProSet(
        int index,
        String type,
        @JsonProperty("weight_kg") Double weightKg,
        Integer reps,
        Double rpe,
        @JsonProperty("distance_meters") Double distanceMeters,
        @JsonProperty("duration_seconds") Integer durationSeconds
    ) {}
}
