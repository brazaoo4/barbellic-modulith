package com.barbellic.coach.internal.service;

import com.barbellic.coach.internal.domain.AiCoachingReportDocument;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

public record VolumeTrendSummary(
    int workoutsLast28Days,
    double totalVolume28DaysKg,
    double weeklyAverageVolumeKg,
    double last7DaysVolumeKg,
    @Nullable Double deltaVs4WeekAvgPct
) {
    public static VolumeTrendSummary fromRecentReports(
        List<AiCoachingReportDocument> reportsLast28Days,
        UUID currentWorkoutId,
        double currentWorkoutVolumeKg,
        Instant referenceTime
    ) {
        Instant windowStart = referenceTime.minus(28, ChronoUnit.DAYS);
        Instant sevenDaysAgo = referenceTime.minus(7, ChronoUnit.DAYS);

        double total28d = currentWorkoutVolumeKg;
        double total7d = currentWorkoutVolumeKg;
        int workoutCount = 1;

        for (AiCoachingReportDocument prior : reportsLast28Days) {
            if (prior.workoutId().equals(currentWorkoutId)) {
                continue;
            }
            Instant priorTime = prior.effectiveWorkoutStartedAt();
            if (priorTime.isBefore(windowStart) || priorTime.isAfter(referenceTime)) {
                continue;
            }
            double vol = prior.metricsSnapshot().totalVolumeKg();
            total28d += vol;
            workoutCount++;
            if (!priorTime.isBefore(sevenDaysAgo)) {
                total7d += vol;
            }
        }
        double weeklyAvg = total28d /4.0;
        Double deltaPct = weeklyAvg > 0.0
            ? Math.round(((total7d - weeklyAvg) / weeklyAvg) * 1000.0) / 10.0
            : null;
        return new VolumeTrendSummary(
            workoutCount,
            Math.round(total28d * 10.0) / 10.0,
            Math.round(weeklyAvg * 10.0) / 10.0,
            Math.round(total7d * 10.0) / 10.0,
            deltaPct
        );
    }
}
