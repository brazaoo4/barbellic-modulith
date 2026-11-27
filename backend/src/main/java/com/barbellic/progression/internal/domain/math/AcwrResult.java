package com.barbellic.progression.internal.domain.math;

import com.barbellic.progression.event.AcwrZone;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

public record AcwrResult(
    double acuteLoad,
    double chronicWeeklyLoad,
    double ratio,
    AcwrZone zone
) {

    public static final int MIN_HISTORY_DAYS = 28;
    public static final int CHRONIC_WINDOW_DAYS = 56;
    public static final int MAX_CHRONIC_WEEKS = 8;
    public static final int MIN_ACTIVE_WEEKS = 2;

    public static AcwrResult compute(
        List<DailyLoad> loads,
        LocalDate today,
        @Nullable LocalDate firstWorkoutDate
    ) {
        if (firstWorkoutDate == null || firstWorkoutDate.isAfter(today.minusDays(MIN_HISTORY_DAYS - 1L))) {
            return new AcwrResult(0, 0, 0, AcwrZone.INSUFFICIENT_DATA);
        }

        long historyDays = ChronoUnit.DAYS.between(firstWorkoutDate, today) + 1;
        int windowWeeks = (int) Math.min(MAX_CHRONIC_WEEKS, Math.max(4L, historyDays / 7L));
        double acute = sumBetween(loads, today.minusDays(6), today);

        double totalChronic = 0.0;
        int activeWeeks = 0;
        for (int week = 0; week < windowWeeks; week++) {
            LocalDate weekEnd = today.minusDays(week * 7L);
            LocalDate weekStart = weekEnd.minusDays(6);
            double weekVol = sumBetween(loads, weekStart, weekEnd);
            totalChronic += weekVol;
            if (weekVol > 0.0) {
                activeWeeks++;
            }
        }

        if (totalChronic <= 0.0 || activeWeeks < MIN_ACTIVE_WEEKS) {
            return new AcwrResult(acute, 0, 0, AcwrZone.INSUFFICIENT_DATA);
        }

        // Blend full window length with active training weeks so rest weeks don't collapse the baseline into false Overload spikes.
        double effectiveWeeks = (windowWeeks + activeWeeks) / 2.0;
        double chronic = totalChronic / effectiveWeeks;
        double ratio = acute / chronic;
        AcwrZone zone = ratio < 0.8 ? AcwrZone.UNDERTRAINED
            : ratio <= 1.3 ? AcwrZone.SWEET_SPOT
            : ratio <= 1.5 ? AcwrZone.CAUTION
            : AcwrZone.DANGER;
        return new AcwrResult(acute, chronic, ratio, zone);
    }

    private static double sumBetween(List<DailyLoad> loads, LocalDate from, LocalDate to) {
        return loads.stream()
            .filter(l -> !l.date().isBefore(from) && !l.date().isAfter(to))
            .mapToDouble(DailyLoad::volumeKg)
            .sum();
    }
}
