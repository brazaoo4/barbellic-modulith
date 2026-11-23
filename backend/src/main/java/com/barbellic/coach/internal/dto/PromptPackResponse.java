package com.barbellic.coach.internal.dto;

import java.time.Instant;
import java.util.UUID;

public record PromptPackResponse(
    UUID workoutId,
    String markdown,
    int estimatedTokens,
    Instant generatedAt
) {
}
