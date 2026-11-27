package com.barbellic.progression.internal.service;

import com.barbellic.ingestion.event.SetType;
import com.barbellic.progression.event.TrendStatus;
import com.barbellic.progression.event.WorkoutAnalyzedEvent;
import com.barbellic.progression.internal.domain.ExerciseProgressionState;
import com.barbellic.progression.internal.domain.ExerciseProgressionStateId;
import com.barbellic.progression.internal.domain.ExerciseTemplate;
import com.barbellic.progression.internal.domain.Workout;
import com.barbellic.progression.internal.domain.WorkoutSet;
import com.barbellic.progression.internal.domain.math.*;
import com.barbellic.progression.internal.repository.BodyMeasurementRepository;
import com.barbellic.progression.internal.repository.ExerciseProgressionStateRepository;
import com.barbellic.progression.internal.repository.WorkoutRepository;
import com.barbellic.progression.internal.repository.WorkoutSetRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ProgressionAnalyzer {

    private static final StrengthMath.RepRange DEFAULT_REP_RANGE = new StrengthMath.RepRange(6, 12);
    private static final double DEFAULT_INCREMENT_KG = 2.5;
    private static final int RECENT_CONTEXT_DAYS = 14;
    private static final int MAX_RECENT_SESSIONS = 6;
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneOffset.UTC);

    private final WorkoutRepository workoutRepository;
    private final WorkoutSetRepository workoutSetRepository;
    private final ExerciseProgressionStateRepository stateRepository;
    private final @Nullable BodyMeasurementRepository bodyMeasurementRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Autowired
    public ProgressionAnalyzer(
        WorkoutRepository workoutRepository,
        WorkoutSetRepository workoutSetRepository,
        ExerciseProgressionStateRepository stateRepository,
        BodyMeasurementRepository bodyMeasurementRepository,
        ApplicationEventPublisher eventPublisher
    ) {
        this.workoutRepository = workoutRepository;
        this.workoutSetRepository = workoutSetRepository;
        this.stateRepository = stateRepository;
        this.bodyMeasurementRepository = bodyMeasurementRepository;
        this.eventPublisher = eventPublisher;
    }

    public ProgressionAnalyzer(
        WorkoutRepository workoutRepository,
        WorkoutSetRepository workoutSetRepository,
        ExerciseProgressionStateRepository stateRepository,
        ApplicationEventPublisher eventPublisher
    ) {
        this(workoutRepository, workoutSetRepository, stateRepository, null, eventPublisher);
    }

    public void recomputeAndPublish(
        Workout workout,
        Map<UUID, ExerciseTemplate> templatesById,
        Map<UUID, Double> currentNonAnomalousBesByExercise,
        List<WorkoutAnalyzedEvent.AnomalyFlag> anomalies
    ) {
        recomputeAndPublish(workout, templatesById, currentNonAnomalousBesByExercise, anomalies, true);
    }

    public void recomputeAndPublish(
        Workout workout,
        Map<UUID, ExerciseTemplate> templatesById,
        Map<UUID, Double> currentNonAnomalousBesByExercise,
        List<WorkoutAnalyzedEvent.AnomalyFlag> anomalies,
        boolean autoGenerateReview
    ) {
        List<WorkoutAnalyzedEvent.ExerciseInsight> insights = new ArrayList<>();
        for (var entry : templatesById.entrySet()) {
            UUID exerciseId = entry.getKey();
            ExerciseTemplate template = entry.getValue();
            Double currentSessionBest = currentNonAnomalousBesByExercise.get(exerciseId);

            insights.add(recomputeExercise(
                workout.getUserId(),
                exerciseId,
                template.getTitle(),
                currentSessionBest,
                template.isUnilateral()
            ));
        }

        AcwrResult acwr = computeAcwr(workout.getUserId());
        List<WorkoutAnalyzedEvent.PerformedExercise> performedExercises = buildPerformedExercises(workout, templatesById);
        List<WorkoutAnalyzedEvent.RecentSession> recentSessions = buildRecentSessions(workout);
        WorkoutAnalyzedEvent.BodySnapshot latestBody = resolveLatestBodySnapshot(workout.getUserId());

        eventPublisher.publishEvent(new WorkoutAnalyzedEvent(
            workout.getUserId(),
            workout.getId(),
            workout.getHevyWorkoutId(),
            workout.getTitle(),
            workout.getDescription(),
            workout.getStartedAt(),
            workout.getEndedAt(),
            workout.getTotalVolumeKg().doubleValue(),
            acwr.zone(),
            acwr.ratio(),
            acwr.acuteLoad(),
            acwr.chronicWeeklyLoad(),
            insights,
            anomalies,
            performedExercises,
            recentSessions,
            latestBody,
            autoGenerateReview
        ));
    }

    public WorkoutAnalyzedEvent.ExerciseInsight recomputeExercise(
        UUID userId,
        UUID exerciseId,
        String exerciseTitle,
        Double currentSessionNonAnomalousBest
    ) {
        return recomputeExercise(userId, exerciseId, exerciseTitle, currentSessionNonAnomalousBest, false);
    }

    public WorkoutAnalyzedEvent.ExerciseInsight recomputeExercise(
        UUID userId,
        UUID exerciseId,
        String exerciseTitle,
        Double currentSessionNonAnomalousBest,
        boolean unilateral
    ) {
        var stateId = new ExerciseProgressionStateId(userId, exerciseId);
        Optional<ExerciseProgressionState> existingOpt = stateRepository.findById(stateId);
        BigDecimal previousBest = existingOpt.map(ExerciseProgressionState::getBestE1rmKg).orElse(null);

        // Always compute true MAX over non-anomalous sets (handles edits & anomaly toggles cleanly)
        BigDecimal trueBest = workoutSetRepository.findMaxNonAnomalousE1rm(userId, exerciseId).orElse(null);

        boolean newPr = currentSessionNonAnomalousBest != null
            && trueBest != null
            && (previousBest == null || trueBest.compareTo(previousBest) > 0)
            && BigDecimal.valueOf(currentSessionNonAnomalousBest)
            .setScale(2, RoundingMode.HALF_UP)
            .compareTo(trueBest) >= 0;

        // Query returns newest -> oldest; reverse to oldest -> newest for TrendAnalyzer!
        List<SessionBest> sessionsOlderFirst = workoutSetRepository
            .findRecentNonAnomalousSessionBests(userId, exerciseId, TrendAnalyzer.DEFAULT_WINDOW)
            .stream()
            .map(p -> new SessionBest(
                p.getStartedAt().atZone(ZoneOffset.UTC).toLocalDate(),
                p.getSessionBest().doubleValue()
            ))
            .collect(Collectors.toCollection(ArrayList::new));
        Collections.reverse(sessionsOlderFirst);

        TrendStatus trend = TrendAnalyzer.classify(sessionsOlderFirst, TrendAnalyzer.DEFAULT_WINDOW);

        BigDecimal suggestedNextWeight = workoutSetRepository.findLatestNonAnomalousTopSet(userId, exerciseId)
            .map(top -> {
                double next = StrengthMath.suggestNextWeight(
                    top.getWeightKg().doubleValue(),
                    StrengthMath.effectiveReps(top.getReps(), unilateral),
                    top.getRpe() != null ? top.getRpe().doubleValue() : null,
                    trend,
                    DEFAULT_REP_RANGE,
                    DEFAULT_INCREMENT_KG
                );
                return BigDecimal.valueOf(next).setScale(2, RoundingMode.HALF_UP);
            })
            .orElse(null);

        ExerciseProgressionState state = existingOpt.orElseGet(() ->
          new ExerciseProgressionState(stateId, trueBest, trend, suggestedNextWeight)
        );
        state.setBestE1rmKg(trueBest);
        state.setTrendStatus(trend);
        state.setSuggestedNextWeightKg(suggestedNextWeight);
        stateRepository.save(state);

        return new WorkoutAnalyzedEvent.ExerciseInsight(
            exerciseId,
            exerciseTitle,
            trueBest != null ? trueBest.doubleValue() : null,
            trend,
            suggestedNextWeight != null ? suggestedNextWeight.doubleValue() : null,
            newPr
        );
    }

    public AcwrResult computeAcwr(UUID userId) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate firstDate = workoutRepository.findFirstWorkoutStartedAt(userId)
            .map(startedAt -> startedAt.atZone(ZoneOffset.UTC).toLocalDate())
            .orElse(null);

        Instant cutoff = today.minusDays(AcwrResult.CHRONIC_WINDOW_DAYS - 1L).atStartOfDay(ZoneOffset.UTC).toInstant();
        List<DailyLoad> loads = workoutRepository
            .findDailyVolumesSince(userId, cutoff)
            .stream()
            .map(w -> new DailyLoad(
                w.getStartedAt().atZone(ZoneOffset.UTC).toLocalDate(),
                w.getTotalVolumeKg().doubleValue()
            ))
            .toList();

        return AcwrResult.compute(loads, today, firstDate);
    }

    private List<WorkoutAnalyzedEvent.PerformedExercise> buildPerformedExercises(
        Workout workout,
        Map<UUID, ExerciseTemplate> templatesById
    ) {
        if (workout.getSets() == null || workout.getSets().isEmpty()) {
            return List.of();
        }
        record BlockKey(int exerciseIndex, UUID exerciseId) {}
        Map<BlockKey, List<WorkoutSet>> grouped = new LinkedHashMap<>();
        workout.getSets().stream()
            .sorted(Comparator.comparingInt(WorkoutSet::getExerciseIndex).thenComparingInt(WorkoutSet::getSetIndex))
            .forEach(s -> grouped.computeIfAbsent(new BlockKey(s.getExerciseIndex(), s.getExerciseId()), _ -> new ArrayList<>()).add(s));

        Map<UUID, String> previousSummaryCache = new HashMap<>();
        List<WorkoutAnalyzedEvent.PerformedExercise> performed = new ArrayList<>(grouped.size());
        for (var entry : grouped.entrySet()) {
            BlockKey key = entry.getKey();
            List<WorkoutSet> sets = entry.getValue();
            ExerciseTemplate template = templatesById.get(key.exerciseId());
            WorkoutSet firstSet = sets.getFirst();

            double cleanVol = 0.0;
            Double sessionBest = null;
            List<WorkoutAnalyzedEvent.PerformedSet> performedSets = new ArrayList<>(sets.size());
            for (WorkoutSet s : sets) {
                Double weight = s.getWeightKg() != null ? s.getWeightKg().doubleValue() : null;
                Double rpe = s.getRpe() != null ? s.getRpe().doubleValue() : null;
                Double distance = s.getDistanceMeters() != null ? s.getDistanceMeters().doubleValue() : null;
                Double e1rm = s.getCalculatedE1rm() != null ? s.getCalculatedE1rm().doubleValue() : null;
                if (s.getSetType() != SetType.WARMUP && !s.isAnomaly()) {
                    if (weight != null && s.getReps() != null) {
                        cleanVol += weight * s.getReps();
                    }
                    if (e1rm != null && (sessionBest == null || e1rm > sessionBest)) {
                        sessionBest = e1rm;
                    }
                }
                performedSets.add(new WorkoutAnalyzedEvent.PerformedSet(
                    s.getSetIndex(),
                    s.getSetType(),
                    weight,
                    s.getReps(),
                    rpe,
                    s.getDurationSec(),
                    distance,
                    e1rm,
                    s.isAnomaly()
                ));
            }

            String previousSummary = previousSummaryCache.computeIfAbsent(
                key.exerciseId(),
                exId -> findPreviousSessionSummary(workout, exId)
            );

            performed.add(new WorkoutAnalyzedEvent.PerformedExercise(
                key.exerciseIndex(),
                key.exerciseId(),
                template != null ? template.getTitle() : "Unknown Exercise",
                template != null ? template.getMuscleGroup() : null,
                template != null ? template.getEquipmentCategory() : null,
                firstSet.getSupersetId(),
                firstSet.getExerciseNotes(),
                firstSet.getRestSeconds(),
                cleanVol,
                sessionBest,
                previousSummary,
                performedSets
            ));
        }
        return performed;
    }

    private @Nullable String findPreviousSessionSummary(Workout workout, UUID exerciseId) {
        List<WorkoutSetRepository.ExerciseSessionHistoryProjection> history =
            workoutSetRepository.findExerciseSessionHistory(workout.getUserId(), exerciseId, 6);
        if (history == null || history.isEmpty()) {
            return null;
        }
        return history.stream()
            .filter(h -> !h.getWorkoutId().equals(workout.getId()) && h.getStartedAt().isBefore(workout.getStartedAt()))
            .filter(h -> !h.isAnomalous())
            .findFirst()
            .map(prev -> {
                var sb = new StringBuilder(SHORT_DATE.format(prev.getStartedAt()));
                if (prev.getTopWeightKg() != null && prev.getTopReps() != null) {
                    sb.append(String.format(Locale.ROOT, ": %.1f kg x %d", prev.getTopWeightKg().doubleValue(), prev.getTopReps()));
                }
                if (prev.getBestE1rmKg() != null) {
                    sb.append(String.format(Locale.ROOT, " (e1RM %.1f kg)", prev.getBestE1rmKg().doubleValue()));
                }
                return sb.toString();
            })
            .orElse(null);
    }

    private List<WorkoutAnalyzedEvent.RecentSession> buildRecentSessions(Workout workout) {
        if (workout.getStartedAt() == null) {
            return List.of();
        }
        Instant since = workout.getStartedAt().minus(RECENT_CONTEXT_DAYS, ChronoUnit.DAYS);
        List<WorkoutRepository.WorkoutSummaryProjection> rows =
            workoutRepository.findRecentWorkoutSummariesSince(workout.getUserId(), since);
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        return rows.stream()
            .filter(r -> !r.getWorkoutId().equals(workout.getId()) && r.getStartedAt().isBefore(workout.getStartedAt()))
            .limit(MAX_RECENT_SESSIONS)
            .map(r -> {
                Integer durationMins = (r.getEndedAt() != null && r.getEndedAt().isAfter(r.getStartedAt()))
                    ? (int) Duration.between(r.getStartedAt(), r.getEndedAt()).toMinutes()
                    : null;
                return new WorkoutAnalyzedEvent.RecentSession(
                    r.getStartedAt(),
                    r.getTitle(),
                    durationMins,
                    r.getTotalVolumeKg().doubleValue(),
                    r.getTotalSets(),
                    r.isHasAnomalies()
                );
            })
            .toList();
    }

    private WorkoutAnalyzedEvent.@Nullable BodySnapshot resolveLatestBodySnapshot(UUID userId) {
        if (bodyMeasurementRepository == null) {
            return null;
        }
        return bodyMeasurementRepository.findFirstByUserIdOrderByTakenAtDesc(userId)
            .map(m -> new WorkoutAnalyzedEvent.BodySnapshot(
                m.getTakenAt(),
                m.getWeightKg() != null ? m.getWeightKg().doubleValue() : null,
                m.getBodyFat() != null ? m.getBodyFat().doubleValue() : null
            ))
            .orElse(null);
    }
}
