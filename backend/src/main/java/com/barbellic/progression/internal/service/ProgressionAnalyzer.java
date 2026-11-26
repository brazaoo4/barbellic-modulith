package com.barbellic.progression.internal.service;

import com.barbellic.progression.event.TrendStatus;
import com.barbellic.progression.event.WorkoutAnalyzedEvent;
import com.barbellic.progression.internal.domain.ExerciseProgressionState;
import com.barbellic.progression.internal.domain.ExerciseProgressionStateId;
import com.barbellic.progression.internal.domain.ExerciseTemplate;
import com.barbellic.progression.internal.domain.Workout;
import com.barbellic.progression.internal.domain.math.*;
import com.barbellic.progression.internal.repository.ExerciseProgressionStateRepository;
import com.barbellic.progression.internal.repository.WorkoutRepository;
import com.barbellic.progression.internal.repository.WorkoutSetRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ProgressionAnalyzer {

    private static final StrengthMath.RepRange DEFAULT_REP_RANGE = new StrengthMath.RepRange(6, 12);
    private static final double DEFAULT_INCREMENT_KG = 2.5;

    private final WorkoutRepository workoutRepository;
    private final WorkoutSetRepository workoutSetRepository;
    private final ExerciseProgressionStateRepository stateRepository;
    private final ApplicationEventPublisher eventPublisher;

    public ProgressionAnalyzer(
        WorkoutRepository workoutRepository,
        WorkoutSetRepository workoutSetRepository,
        ExerciseProgressionStateRepository stateRepository,
        ApplicationEventPublisher eventPublisher
    ) {
        this.workoutRepository = workoutRepository;
        this.workoutSetRepository = workoutSetRepository;
        this.stateRepository = stateRepository;
        this.eventPublisher = eventPublisher;
    }

    public void recomputeAndPublish(
        Workout workout,
        Map<UUID, ExerciseTemplate> templatesById,
        Map<UUID, Double> currentNonAnomalousBesByExercise,
        List<WorkoutAnalyzedEvent.AnomalyFlag> anomalies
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
                currentSessionBest
            ));
        }

        AcwrResult acwr = computeAcwr(workout.getUserId());

        eventPublisher.publishEvent(new WorkoutAnalyzedEvent(
            workout.getUserId(),
            workout.getId(),
            workout.getHevyWorkoutId(),
            workout.getStartedAt(),
            workout.getTotalVolumeKg().doubleValue(),
            acwr.zone(),
            acwr.ratio(),
            insights,
            anomalies
        ));
    }

    public WorkoutAnalyzedEvent.ExerciseInsight recomputeExercise(
        UUID userId,
        UUID exerciseId,
        String exerciseTitle,
        Double currentSessionNonAnomalousBest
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
                    top.getReps(),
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
        LocalDate firstDate = workoutRepository.findTopByUserIdOrderByStartedAtAsc(userId)
            .map(w -> w.getStartedAt().atZone(ZoneOffset.UTC).toLocalDate())
            .orElse(null);

        Instant cutoff = today.minusDays(27).atStartOfDay(ZoneOffset.UTC).toInstant();
        List<DailyLoad> loads = workoutRepository
            .findByUserIdAndStartedAtGreaterThanEqualOrderByStartedAtDesc(userId, cutoff)
            .stream()
            .map(w -> new DailyLoad(
                w.getStartedAt().atZone(ZoneOffset.UTC).toLocalDate(),
                w.getTotalVolumeKg().doubleValue()
            ))
            .toList();

        return AcwrResult.compute(loads, today, firstDate);
    }
}
