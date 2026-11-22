package com.barbellic.progression.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class WorkoutAnomalyOverrideId implements Serializable {
    @Column(name = "user_id", nullable = false)
    private UUID userId;
    @Column(name = "hevy_workout_id", nullable = false)
    private String hevyWorkoutId;
    @Column(name = "exercise_key", nullable = false)
    private String exerciseKey;

    protected WorkoutAnomalyOverrideId() {}

    public WorkoutAnomalyOverrideId(UUID userId, String hevyWorkoutId, String exerciseKey) {
        this.userId = userId;
        this.hevyWorkoutId = hevyWorkoutId;
        this.exerciseKey = exerciseKey;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getHevyWorkoutId() {
        return hevyWorkoutId;
    }

    public String getExerciseKey() {
        return exerciseKey;
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) return false;
        WorkoutAnomalyOverrideId that = (WorkoutAnomalyOverrideId) o;
        return Objects.equals(userId, that.userId) && Objects.equals(hevyWorkoutId, that.hevyWorkoutId) && Objects.equals(exerciseKey, that.exerciseKey);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, hevyWorkoutId, exerciseKey);
    }
}
