package com.barbellic.coach.internal.dto;

import org.jspecify.annotations.Nullable;

import java.util.UUID;

public record CreateContextNoteRequest(
    @Nullable String text,
    @Nullable UUID relatedWorkoutId
) {
}
