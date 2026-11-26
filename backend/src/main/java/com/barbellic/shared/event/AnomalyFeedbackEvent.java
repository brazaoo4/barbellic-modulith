package com.barbellic.shared.event;

import org.springframework.modulith.events.Externalized;

import java.time.Instant;
import java.util.UUID;

@Externalized("hevy.anomaly.feedback::#{#this.userId().toString()}")
public record AnomalyFeedbackEvent(
    UUID userId,
    UUID workoutId,
    UUID exerciseId,
    boolean confirmedAnomaly,
    Instant occurredAt
) {
}
