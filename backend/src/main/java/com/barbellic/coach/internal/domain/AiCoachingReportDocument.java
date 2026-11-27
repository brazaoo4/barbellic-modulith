package com.barbellic.coach.internal.domain;

import com.barbellic.coach.event.AiProviderType;
import com.barbellic.ingestion.event.SetType;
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
    Instant generatedAt,
    @Nullable List<ChatMessage> conversation
) {
    public static final int MAX_CONVERSATION_MESSAGES = 20;

    public AiCoachingReportDocument(
        @Nullable String id,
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
        this(
            id, userId, workoutId, hevyWorkoutId, workoutStartedAt,
            modelProvider, fallbackUsed, fallbackReason, analysisMarkdown,
            portablePromptPackMarkdown, estimatedPromptTokens, metricsSnapshot, generatedAt, List.of()
        );
    }

    public record ChatMessage(
        String role,
        String content,
        Instant createdAt
    ) {}

    public List<ChatMessage> safeConversation() {
        return conversation != null ? conversation : List.of();
    }

    public Instant effectiveWorkoutStartedAt() {
        return workoutStartedAt != null ? workoutStartedAt : generatedAt;
    }

    public record WorkoutMetricsSnapshot(
        @Nullable String workoutTitle,
        @Nullable String workoutDescription,
        @Nullable Instant workoutStartedAt,
        @Nullable Instant workoutEndedAt,
        double totalVolumeKg,
        AcwrZone acwrZone,
        double acwrRatio,
        @Nullable Double acwrAcuteLoadKg,
        @Nullable Double acwrChronicWeeklyLoadKg,
        List<ExerciseSnapshot> exercises,
        List<AnomalySnapshot> anomalies,
        @Nullable List<PerformedExerciseSnapshot> performedExercises,
        @Nullable List<RecentSessionSnapshot> recentSessions,
        @Nullable BodyMeasurementSnapshot latestBodyMeasurement
    ) {
        public WorkoutMetricsSnapshot(
            double totalVolumeKg,
            AcwrZone acwrZone,
            double acwrRatio,
            List<ExerciseSnapshot> exercises,
            List<AnomalySnapshot> anomalies
        ) {
            this(null, null, null, null, totalVolumeKg, acwrZone, acwrRatio, 0.0, 0.0, exercises, anomalies, List.of(), List.of(), null);
        }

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

            List<PerformedExerciseSnapshot> performedSnapshots = event.performedExercises() == null
                ? List.of()
                : event.performedExercises().stream()
                    .map(pe -> new PerformedExerciseSnapshot(
                        pe.exerciseIndex(),
                        pe.exerciseId(),
                        pe.exerciseTitle(),
                        pe.muscleGroup(),
                        pe.equipmentCategory(),
                        pe.supersetId(),
                        pe.exerciseNotes(),
                        pe.restSeconds(),
                        pe.cleanVolumeKg(),
                        pe.sessionBestE1rmKg(),
                        pe.previousSessionSummary(),
                        pe.sets().stream()
                            .map(s -> new PerformedSetSnapshot(
                                s.setIndex(),
                                s.setType(),
                                s.weightKg(),
                                s.reps(),
                                s.rpe(),
                                s.durationSec(),
                                s.distanceMeters(),
                                s.calculatedE1rm(),
                                s.anomalous()
                            ))
                            .toList()
                    ))
                    .toList();

            List<RecentSessionSnapshot> recentSnapshots = event.recentSessions() == null
                ? List.of()
                : event.recentSessions().stream()
                    .map(rs -> new RecentSessionSnapshot(
                        rs.startedAt(),
                        rs.title(),
                        rs.durationMinutes(),
                        rs.totalVolumeKg(),
                        rs.totalSets(),
                        rs.hasAnomalies()
                    ))
                    .toList();

            BodyMeasurementSnapshot bodySnapshot = event.latestBodyMeasurement() != null
                ? new BodyMeasurementSnapshot(
                    event.latestBodyMeasurement().takenAt(),
                    event.latestBodyMeasurement().weightKg(),
                    event.latestBodyMeasurement().bodyFatPct()
                )
                : null;

            return new WorkoutMetricsSnapshot(
                event.workoutTitle(),
                event.workoutDescription(),
                event.workoutStartedAt(),
                event.workoutEndedAt(),
                event.totalVolumeKg(),
                event.acwrZone(),
                event.acwrRatio(),
                event.acwrAcuteLoadKg(),
                event.acwrChronicWeeklyLoadKg(),
                exerciseSnapshots,
                anomalySnapshots,
                performedSnapshots,
                recentSnapshots,
                bodySnapshot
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
    ) {}

    public record AnomalySnapshot(
        UUID exerciseId,
        int exerciseIndex,
        String exerciseTitle,
        double calculatedE1rm,
        double baselineMedianE1rm,
        double deviationPct
    ) {}

    public record PerformedExerciseSnapshot(
        int exerciseIndex,
        UUID exerciseId,
        String exerciseTitle,
        @Nullable String muscleGroup,
        @Nullable String equipmentCategory,
        @Nullable Integer supersetId,
        @Nullable String exerciseNotes,
        @Nullable Integer restSeconds,
        double cleanVolumeKg,
        @Nullable Double sessionBestE1rmKg,
        @Nullable String previousSessionSummary,
        List<PerformedSetSnapshot> sets
    ) {}

    public record PerformedSetSnapshot(
        int setIndex,
        SetType setType,
        @Nullable Double weightKg,
        @Nullable Integer reps,
        @Nullable Double rpe,
        @Nullable Integer durationSec,
        @Nullable Double distanceMeters,
        @Nullable Double calculatedE1rm,
        boolean anomalous
    ) {}

    public record RecentSessionSnapshot(
        Instant startedAt,
        String title,
        @Nullable Integer durationMinutes,
        double totalVolumeKg,
        int totalSets,
        boolean hasAnomalies
    ) {}

    public record BodyMeasurementSnapshot(
        Instant takenAt,
        @Nullable Double weightKg,
        @Nullable Double bodyFatPct
    ) {}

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
            generatedAt.truncatedTo(ChronoUnit.MILLIS),
            List.of()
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
            refreshedAt.truncatedTo(ChronoUnit.MILLIS),
            safeConversation()
        );
    }

    public AiCoachingReportDocument withCoachingAnalysis(
        AiProviderType freshProvider,
        String freshAnalysisMarkdown,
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
            freshProvider,
            false,
            null,
            freshAnalysisMarkdown,
            freshPromptPackMarkdown,
            freshEstimatedTokens,
            metricsSnapshot,
            refreshedAt.truncatedTo(ChronoUnit.MILLIS),
            safeConversation()
        );
    }

    public AiCoachingReportDocument withConversation(
        List<ChatMessage> updatedConversation,
        Instant updatedAt
    ) {
        List<ChatMessage> trimmed = updatedConversation.size() > MAX_CONVERSATION_MESSAGES
            ? List.copyOf(updatedConversation.subList(updatedConversation.size() - MAX_CONVERSATION_MESSAGES, updatedConversation.size()))
            : List.copyOf(updatedConversation);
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
            portablePromptPackMarkdown,
            estimatedPromptTokens,
            metricsSnapshot,
            updatedAt.truncatedTo(ChronoUnit.MILLIS),
            trimmed
        );
    }
}
