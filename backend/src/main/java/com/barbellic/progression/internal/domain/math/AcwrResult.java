package com.barbellic.progression.internal.domain.math;

import com.barbellic.progression.event.AcwrZone;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.List;

public record AcwrResult(
    double acuteLoad,
    double chronicWeeklyLoad,
    double ratio,
    AcwrZone zone
) {

    public static AcwrResult compute(
        List<DailyLoad> loads,
        LocalDate today,
        @Nullable LocalDate firstWorkoutDate
    ) {
        if (firstWorkoutDate == null || firstWorkoutDate.isAfter(today.minusDays(27))) {
            return new AcwrResult(0, 0, 0, AcwrZone.INSUFFICIENT_DATA);
        }
        double acute = sumBetween(loads, today.minusDays(6), today);
        double chronic = sumBetween(loads, today.minusDays(27), today) / 4.0;
        if (chronic <= 0) {
            return new AcwrResult(acute, 0, 0, AcwrZone.INSUFFICIENT_DATA);
        }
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
