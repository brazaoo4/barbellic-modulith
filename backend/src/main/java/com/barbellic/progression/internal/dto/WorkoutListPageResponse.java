package com.barbellic.progression.internal.dto;

import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record WorkoutListPageResponse(
    List<WorkoutSummaryItem> items,
    int page,
    int size,
    long totalElements,
    int totalPages,
    boolean hasNext
) {
    public record WorkoutSummaryItem(
        UUID workoutId,
        String title,
        Instant startedAt,
        @Nullable Instant endedAt,
        double totalVolumeKg,
        int totalSets,
        int exerciseCount,
        boolean hasAnomalies
    ) {}
}
