package com.barbellic.ingestion.internal.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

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
        @Nullable String description,
        @JsonProperty("start_time") Long startTime,
        @JsonProperty("end_time") Long endTime,
        List<HevyWebExercise> exercises
    ) {
        public HevyWebWorkout(String id, String name, Long startTime, Long endTime, List<HevyWebExercise> exercises) {
            this(id, name, null, startTime, endTime, exercises);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record HevyWebExercise(
        @Nullable Integer index,
        String id,
        String title,
        @JsonProperty("exercise_template_id") @Nullable String exerciseTemplateId,
        @JsonProperty("template_id") @Nullable String templateId,
        @Nullable String notes,
        @JsonProperty("superset_id") @Nullable Integer supersetId,
        @JsonProperty("muscle_group") @Nullable String muscleGroup,
        @JsonProperty("equipment_category") @Nullable String equipmentCategory,
        @JsonProperty("rest_seconds") @Nullable Integer restSeconds,
        List<HevyWebSet> sets
    ) {
        public HevyWebExercise(String id, String title, List<HevyWebSet> sets) {
            this(0, id, title, null, null, null, null, null, null, null, sets);
        }

        public HevyWebExercise(
            @Nullable Integer index,
            String id,
            String title,
            @Nullable String exerciseTemplateId,
            @Nullable String templateId,
            List<HevyWebSet> sets
        ) {
            this(index, id, title, exerciseTemplateId, templateId, null, null, null, null, null, sets);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record HevyWebSet(
        int index,
        @JsonProperty("set_type") @Nullable String setType,
        @JsonProperty("type") @Nullable String type,
        @JsonProperty("indicator") @Nullable String indicator,
        @JsonProperty("weight_kg") @Nullable Double weightKg,
        @Nullable Integer reps,
        @Nullable Double rpe,
        @JsonProperty("duration_seconds") @Nullable Integer durationSeconds,
        @JsonProperty("distance_meters") @Nullable Double distanceMeters
    ) {
        public HevyWebSet(int index, @Nullable Double weightKg, @Nullable Integer reps, @Nullable Double rpe) {
            this(index, null, null, null, weightKg, reps, rpe, null, null);
        }
    }
}
