package com.barbellic.progression.internal.dto;

import com.barbellic.progression.internal.domain.BodyMeasurement;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

public record BodyMeasurementResponse(
    UUID id,
    Instant takenAt,
    @Nullable Double weightKg,
    @Nullable Double bodyFat,
    @Nullable String notes,
    Instant createdAt
) {
    public static BodyMeasurementResponse fromEntity(BodyMeasurement entity) {
        return new BodyMeasurementResponse(
            entity.getId(),
            entity.getTakenAt(),
            entity.getWeightKg() != null ? entity.getWeightKg().doubleValue() : null,
            entity.getBodyFat() != null ? entity.getBodyFat().doubleValue() : null,
            entity.getNotes(),
            entity.getCreatedAt()
        );
    }
}
