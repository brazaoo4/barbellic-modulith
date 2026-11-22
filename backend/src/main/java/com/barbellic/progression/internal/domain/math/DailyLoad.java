package com.barbellic.progression.internal.domain.math;

import java.time.LocalDate;

public record DailyLoad(
    LocalDate date,
    double volumeKg
) {
}
