package com.barbellic.progression.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class ExerciseProgressionStateId implements Serializable {
    @Column(name = "user_id", nullable = false)
    private UUID userId;
    @Column(name = "exercise_id", nullable = false)
    private UUID exerciseId;

    protected ExerciseProgressionStateId() {}

    public ExerciseProgressionStateId(UUID userId, UUID exerciseId) {
        this.userId = userId;
        this.exerciseId = exerciseId;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getExerciseId() {
        return exerciseId;
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) return false;
        ExerciseProgressionStateId that = (ExerciseProgressionStateId) o;
        return Objects.equals(userId, that.userId) && Objects.equals(exerciseId, that.exerciseId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, exerciseId);
    }
}
