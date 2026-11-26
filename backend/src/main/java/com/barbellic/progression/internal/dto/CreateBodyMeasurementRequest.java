package com.barbellic.progression.internal.dto;

import org.jspecify.annotations.Nullable;

import java.time.Instant;

public record CreateBodyMeasurementRequest(
    Instant takenAt,
    @Nullable Double weightKg,
    @Nullable Double bodyFat,
    @Nullable String notes
) {}
