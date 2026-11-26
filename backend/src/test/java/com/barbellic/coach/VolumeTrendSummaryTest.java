package com.barbellic.coach;

import com.barbellic.coach.event.AiProviderType;
import com.barbellic.coach.internal.domain.AiCoachingReportDocument;
import com.barbellic.coach.internal.service.VolumeTrendSummary;
import com.barbellic.progression.event.AcwrZone;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class VolumeTrendSummaryTest {

    private final UUID userId = UUID.randomUUID();
    private final Instant referenceTime = Instant.parse("2026-11-22T12:00:00Z");

    @Test
    @DisplayName("fromRecentReports: buckets historical backfill by workoutStartedAt instead of shared generatedAt")
    void fromRecentReports_backfill_bucketsByWorkoutStartedAt() {
        Instant sharedGeneratedAt = Instant.parse("2026-11-26T18:00:00Z");
        var dayMinus25 = report(2000.0, referenceTime.minus(25, ChronoUnit.DAYS), sharedGeneratedAt);
        var dayMinus14 = report(3000.0, referenceTime.minus(14, ChronoUnit.DAYS), sharedGeneratedAt);
        var dayMinus9 = report(4000.0, referenceTime.minus(9, ChronoUnit.DAYS), sharedGeneratedAt);
        var dayMinus3 = report(5000.0, referenceTime.minus(3, ChronoUnit.DAYS), sharedGeneratedAt);
        // Outside 28-day window and future workout after referenceTime must both be ignored
        var dayMinus30 = report(9999.0, referenceTime.minus(30, ChronoUnit.DAYS), sharedGeneratedAt);
        var dayPlus2 = report(8888.0, referenceTime.plus(2, ChronoUnit.DAYS), sharedGeneratedAt);

        VolumeTrendSummary summary = VolumeTrendSummary.fromRecentReports(
            List.of(dayMinus25, dayMinus14, dayMinus9, dayMinus3, dayMinus30, dayPlus2),
            UUID.randomUUID(),
            6000.0,
            referenceTime
        );

        assertThat(summary.workoutsLast28Days()).isEqualTo(5);
        assertThat(summary.totalVolume28DaysKg()).isEqualTo(20000.0);
        assertThat(summary.weeklyAverageVolumeKg()).isEqualTo(5000.0);
        assertThat(summary.last7DaysVolumeKg()).isEqualTo(11000.0);
        assertThat(summary.deltaVs4WeekAvgPct()).isEqualTo(120.0);
    }

    @Test
    @DisplayName("fromRecentReports: legacy Mongo documents without workoutStartedAt fall back safely to generatedAt")
    void fromRecentReports_nullWorkoutStartedAt_fallsBackToGeneratedAt() {
        var legacyRecent = report(2500.0, null, referenceTime.minus(2, ChronoUnit.DAYS));
        var legacyOlder = report(1500.0, null, referenceTime.minus(12, ChronoUnit.DAYS));

        VolumeTrendSummary summary = VolumeTrendSummary.fromRecentReports(
            List.of(legacyRecent, legacyOlder),
            UUID.randomUUID(),
            4000.0,
            referenceTime
        );

        assertThat(summary.workoutsLast28Days()).isEqualTo(3);
        assertThat(summary.totalVolume28DaysKg()).isEqualTo(8000.0);
        assertThat(summary.last7DaysVolumeKg()).isEqualTo(6500.0);
    }

    private AiCoachingReportDocument report(double volumeKg, Instant workoutStartedAt, Instant generatedAt) {
        return AiCoachingReportDocument.createOrReplace(
            UUID.randomUUID().toString(),
            userId,
            UUID.randomUUID(),
            "hevy_" + UUID.randomUUID(),
            workoutStartedAt,
            AiProviderType.PROMPT_PACK_ONLY,
            false,
            null,
            null,
            "prompt",
            42,
            new AiCoachingReportDocument.WorkoutMetricsSnapshot(volumeKg, AcwrZone.SWEET_SPOT, 1.0, List.of(), List.of()),
            generatedAt
        );
    }
}
