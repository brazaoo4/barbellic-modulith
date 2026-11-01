package com.barbellic.ingestion.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.util.Objects;
import java.util.UUID;

@Embeddable
public class HevyWorkoutSyncDataId {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "hevy_workout_id", nullable = false)
    private String hevyWorkoutId;

    public HevyWorkoutSyncDataId() {}

    public HevyWorkoutSyncDataId(UUID userId, String hevyWorkoutId) {
        this.userId = userId;
        this.hevyWorkoutId = hevyWorkoutId;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public String getHevyWorkoutId() {
        return hevyWorkoutId;
    }

    public void setHevyWorkoutId(String hevyWorkoutId) {
        this.hevyWorkoutId = hevyWorkoutId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof HevyWorkoutSyncDataId that)) return false;
        return Objects.equals(userId, that.userId) && Objects.equals(hevyWorkoutId, that.hevyWorkoutId);
    }
    @Override
    public int hashCode() {
        return Objects.hash(userId, hevyWorkoutId);
    }
}
