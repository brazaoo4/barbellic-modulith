package com.barbellic.progression.internal.dto;

import java.time.LocalDate;

public record WeeklyVolumePoint(
    LocalDate weekStart,
    double totalVolumeKg,
    int workoutCount
) {}
