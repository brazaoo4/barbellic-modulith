package com.barbellic.progression.internal.service;

import com.barbellic.progression.internal.domain.AnomalyResolution;
import com.barbellic.progression.internal.domain.WorkoutAnomalyOverrideId;
import com.barbellic.progression.internal.repository.WorkoutAnomalyOverrideRepository;
import com.barbellic.progression.internal.repository.WorkoutSetRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class PlateauAnalyzer {

    public static final int MIN_BASELINE_SESSIONS = 4;
    public static final double OUTLIER_THRESHOLD_PCT  = 25.0;

    private final WorkoutSetRepository workoutSetRepository;
    private final WorkoutAnomalyOverrideRepository overrideRepository;

    public PlateauAnalyzer(
        WorkoutSetRepository workoutSetRepository,
        WorkoutAnomalyOverrideRepository overrideRepository
    ) {
        this.workoutSetRepository = workoutSetRepository;
        this.overrideRepository = overrideRepository;
    }

    public record AnomalyAssessment(
        boolean anomaly,
        double baselineMedianE1rm,
        double deviationPct,
        boolean userConfirmed
    ) {
        public AnomalyAssessment(boolean anomaly, double baselineMedianE1rm, double deviationPct) {
            this(anomaly, baselineMedianE1rm, deviationPct, false);
        }
    }

    public Optional<AnomalyAssessment> assessSession(
        UUID userId,
        UUID exerciseId,
        String hevyWorkoutId,
        String exerciseKey,
        Instant currentStartedAt,
        double sessionTopE1rm
    ) {
        if (sessionTopE1rm <= 0) {
            return Optional.empty();
        }

        //Respect user decision
        var overrideId = new WorkoutAnomalyOverrideId(userId, hevyWorkoutId, exerciseKey);
        var override = overrideRepository.findById(overrideId);
        if (override.isPresent()) {
            if (override.get().getResolution() == AnomalyResolution.CONFIRMED_REAL) {
                return Optional.empty();
            }
            if (override.get().getResolution() == AnomalyResolution.CONFIRMED_ANOMALY) {
                return Optional.of(new AnomalyAssessment(true, 0.0, 0.0, true));
            }
        }

        //fetch prior 4 normal e1RMs
        List<BigDecimal> recent = workoutSetRepository.findRecentSessionBestE1rm(
            userId, exerciseId, currentStartedAt
        );
        if (recent.size() < MIN_BASELINE_SESSIONS) {
            return Optional.empty();
        }

        double median = calculateMedian(recent);
        if (median <= 0){
            return Optional.empty();
        }

        double deviationPct = Math.abs((sessionTopE1rm - median) / median) * 100.0;
        if (deviationPct > OUTLIER_THRESHOLD_PCT ) {
            return Optional.of(new AnomalyAssessment(true, median, deviationPct));
        }
        return Optional.empty();
    }

    static double calculateMedian(List<BigDecimal> values) {
        List<Double> sorted = values.stream()
            .map(BigDecimal::doubleValue)
            .sorted()
            .toList();
        int n = sorted.size();
        if (n % 2 == 1) {
            return sorted.get(n/2);
        }
        return  (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
    }
}
