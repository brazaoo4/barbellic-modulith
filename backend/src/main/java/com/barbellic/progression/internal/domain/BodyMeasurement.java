package com.barbellic.progression.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "body_measurements")
public class BodyMeasurement {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "taken_at", nullable = false)
    private Instant takenAt;

    @Column(name = "weight_kg", precision = 5, scale = 2)
    private @Nullable BigDecimal weightKg;

    @Column(name = "body_fat", precision = 4, scale = 2)
    private @Nullable BigDecimal bodyFat;

    @Column(name = "notes")
    private @Nullable String notes;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected BodyMeasurement() {}

    public BodyMeasurement(
        UUID userId,
        Instant takenAt,
        @Nullable BigDecimal weightKg,
        @Nullable BigDecimal bodyFat,
        @Nullable String notes
    ) {
        this.userId = userId;
        this.takenAt = takenAt;
        this.weightKg = weightKg;
        this.bodyFat = bodyFat;
        this.notes = notes;
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public Instant getTakenAt() { return takenAt; }
    public @Nullable BigDecimal getWeightKg() { return weightKg; }
    public @Nullable BigDecimal getBodyFat() { return bodyFat; }
    public @Nullable String getNotes() { return notes; }
    public Instant getCreatedAt() { return createdAt; }
}
