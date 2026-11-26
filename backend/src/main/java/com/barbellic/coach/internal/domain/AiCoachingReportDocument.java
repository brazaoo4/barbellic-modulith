package com.barbellic.coach.internal.domain;

import com.barbellic.coach.event.AiProviderType;
import com.barbellic.progression.event.AcwrZone;
import com.barbellic.progression.event.TrendStatus;
import com.barbellic.progression.event.WorkoutAnalyzedEvent;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Document(collection = "ai_coaching_reports")
@CompoundIndex(
    name = "idx_report_user_workout_unique",
    def = "{'userId': 1, 'workoutId': 1}",
    unique = true
)
@CompoundIndex(
    name = "idx_report_user_generated",
    def = "{'userId': 1, 'generatedAt': -1}"
)
@CompoundIndex(
    name = "idx_report_user_workout_started",
    def = "{'userId': 1, 'workoutStartedAt': -1}"
)
public record AiCoachingReportDocument(
    @Id @Nullable String id,
    UUID userId,
    UUID workoutId,
    String hevyWorkoutId,
    @Nullable Instant workoutStartedAt,
    AiProviderType modelProvider,
    boolean fallbackUsed,
    @Nullable String fallbackReason,
    @Nullable String analysisMarkdown,
    String portablePromptPackMarkdown,
    int estimatedPromptTokens,
    WorkoutMetricsSnapshot metricsSnapshot,
    Instant generatedAt
) {
    public Instant effectiveWorkoutStartedAt() {
        return workoutStartedAt != null ? workoutStartedAt : generatedAt;
    }
    public record WorkoutMetricsSnapshot(
        double totalVolumeKg,
        AcwrZone acwrZone,
        double acwrRatio,
        List<ExerciseSnapshot> exercises,
        List<AnomalySnapshot> anomalies
    ) {
        public static WorkoutMetricsSnapshot fromEvent(WorkoutAnalyzedEvent event) {
            List<ExerciseSnapshot> exerciseSnapshots = event.exercises().stream()
                .map(ex -> new ExerciseSnapshot(
                    ex.exerciseId(),
                    ex.exerciseTitle(),
                    ex.bestE1rmKg(),
                    ex.trend(),
                    ex.suggestedNextWeightKg(),
                    ex.newPersonalRecord()
                ))
                .toList();

            List<AnomalySnapshot> anomalySnapshots = event.anomalies().stream()
                .map(an -> new AnomalySnapshot(
                    an.exerciseId(),
                    an.exerciseIndex(),
                    an.exerciseTitle(),
                    an.calculatedE1rm(),
                    an.baselineMedianE1rm(),
                    an.deviationPct()
                ))
                .toList();

            return new WorkoutMetricsSnapshot(
                event.totalVolumeKg(),
                event.acwrZone(),
                event.acwrRatio(),
                exerciseSnapshots,
                anomalySnapshots
            );
        }
    }

    public record ExerciseSnapshot(
        UUID exerciseId,
        String exerciseTitle,
        @Nullable Double bestE1rmKg,
        TrendStatus trend,
        @Nullable Double suggestedNextWeightKg,
        boolean newPersonalRecord
    ) {
    }

    public record AnomalySnapshot(
       UUID exerciseId,
       int exerciseIndex,
       String exerciseTitle,
       double calculatedE1rm,
       double baselineMedianE1rm,
       double deviationPct
    ) {
    }

    public static AiCoachingReportDocument createOrReplace(
        @Nullable String existingId,
        UUID userId,
        UUID workoutId,
        String hevyWorkoutId,
        @Nullable Instant workoutStartedAt,
        AiProviderType modelProvider,
        boolean fallbackUsed,
        @Nullable String fallbackReason,
        @Nullable String analysisMarkdown,
        String portablePromptPackMarkdown,
        int estimatedPromptTokens,
        WorkoutMetricsSnapshot metricsSnapshot,
        Instant generatedAt
    ) {
        return new AiCoachingReportDocument(
            existingId,
            userId,
            workoutId,
            hevyWorkoutId,
            workoutStartedAt != null ? workoutStartedAt.truncatedTo(ChronoUnit.MILLIS) : null,
            modelProvider,
            fallbackUsed,
            fallbackReason,
            analysisMarkdown,
            portablePromptPackMarkdown,
            estimatedPromptTokens,
            metricsSnapshot,
            generatedAt.truncatedTo(ChronoUnit.MILLIS)
        );
    }

    public AiCoachingReportDocument withRefreshedPromptPack(
        String freshPromptPackMarkdown,
        int freshEstimatedTokens,
        Instant refreshedAt
    ) {
        return new AiCoachingReportDocument(
            id,
            userId,
            workoutId,
            hevyWorkoutId,
            workoutStartedAt,
            modelProvider,
            fallbackUsed,
            fallbackReason,
            analysisMarkdown,
            freshPromptPackMarkdown,
            freshEstimatedTokens,
            metricsSnapshot,
            refreshedAt.truncatedTo(ChronoUnit.MILLIS)
        );
    }
}
