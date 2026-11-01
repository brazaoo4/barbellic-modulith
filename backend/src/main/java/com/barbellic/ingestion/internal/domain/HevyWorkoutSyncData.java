package com.barbellic.ingestion.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "hevy_workout_sync_state")
public class HevyWorkoutSyncData {

    @EmbeddedId
    private HevyWorkoutSyncDataId hevyWorkoutSyncDataId;

    @Column(name = "payload_hash", length = 64, nullable = false)
    private String payloadHash;

    @Column(name = "synced_at", nullable = false)
    @UpdateTimestamp
    private Instant syncedAt;

    public HevyWorkoutSyncData() {}

    public HevyWorkoutSyncData(UUID userId, String hevyWorkoutId, String payloadHash) {
        this.hevyWorkoutSyncDataId = new HevyWorkoutSyncDataId(userId, hevyWorkoutId);
        this.payloadHash = payloadHash;
    }

    public HevyWorkoutSyncDataId getHevyWorkoutSyncDataId() {
        return hevyWorkoutSyncDataId;
    }

    public String getPayloadHash() {
        return payloadHash;
    }

    public void setPayloadHash(String payloadHash) {
        this.payloadHash = payloadHash;
    }

    public Instant getSyncedAt() {
        return syncedAt;
    }

    public void setSyncedAt(Instant syncedAt) {
        this.syncedAt = syncedAt;
    }

    public HevyWorkoutSyncData withHash(String payloadHash) {
        this.payloadHash = payloadHash;
        return this;
    }
}
