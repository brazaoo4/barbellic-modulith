package com.barbellic.coach.event;

import org.jspecify.annotations.Nullable;
import org.springframework.modulith.events.Externalized;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Externalized("hevy.coach.report.ready::#{#this.userId().toString()}")
public record CoachReportReadyEvent(
    UUID userId,
    UUID workoutId,
    String reportId,
    AiProviderType modelProvider,
    boolean promptPackOnly,
    @Nullable String analysisMarkdown,
    String summaryHeadline,
    List<AnomalyPrompt> anomalies,
    Instant generatedAt
) {
    public record AnomalyPrompt(
        UUID exerciseId,
        int exerciseIndex,
        String exerciseTitle,
        double calculatedE1rm,
        double baselineMedianE1rm,
        double deviationPct
    ) {
    }
}
