package com.barbellic.notification.internal.domain;

import com.barbellic.coach.event.CoachReportReadyEvent;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record FormattedCoachMessage(
    UUID userId,
    UUID workoutId,
    String reportId,
    String summaryHeadline,
    boolean promptPackOnly,
    @Nullable String analysisMarkdown,
    List<CoachReportReadyEvent.AnomalyPrompt> anomalies,
    Instant generatedAt
) {
}
