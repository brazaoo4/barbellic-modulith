package com.barbellic.ingestion.internal.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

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
        @Nullable String description,
        @JsonProperty("start_time") String startTime,
        @JsonProperty("end_time") String endTime,
        @JsonProperty("updated_at") String updatedAt,
        List<ProExercise> exercises
    ) {
        public ProWorkout(String id, String title, String startTime, String endTime, String updatedAt, List<ProExercise> exercises) {
            this(id, title, null, startTime, endTime, updatedAt, exercises);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ProExercise(
        int index,
        String title,
        @Nullable String notes,
        @JsonProperty("exercise_template_id") String exerciseTemplateId,
        @JsonProperty("superset_id") @Nullable Integer supersetId,
        List<ProSet> sets
    ) {
        public ProExercise(int index, String title, String exerciseTemplateId, List<ProSet> sets) {
            this(index, title, null, exerciseTemplateId, null, sets);
        }
    }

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
