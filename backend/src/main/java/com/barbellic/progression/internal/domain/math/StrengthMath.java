package com.barbellic.progression.internal.domain.math;

import com.barbellic.progression.event.TrendStatus;
import org.jspecify.annotations.Nullable;

import java.util.OptionalDouble;

public final class StrengthMath {

    public static final int MAX_RELIABLE_REPS = 12;

    public record RepRange(int min, int max) {}

    private StrengthMath() {}

    public static int effectiveReps(int loggedReps, boolean unilateral) {
        if (loggedReps <= 0) {
            return 0;
        }
        return unilateral ? Math.max(1, loggedReps / 2) : loggedReps;
    }

    public static OptionalDouble brzyckiE1rm(double weightKg, int reps) {
        if (weightKg <= 0 || reps < 1 || reps > MAX_RELIABLE_REPS) {
            return OptionalDouble.empty();
        }
        if (reps == 1) {
            return OptionalDouble.of(weightKg);
        }
        return OptionalDouble.of(weightKg * 36.0 / (37.0 - reps));
    }

    public static OptionalDouble brzyckiE1rm(double weightKg, int reps, boolean unilateral) {
        return brzyckiE1rm(weightKg, effectiveReps(reps, unilateral));
    }

    public static double suggestNextWeight(
        double lastTopSetKg,
        int lastTopSetReps,
        @Nullable Double lastRpe,
        TrendStatus trend,
        RepRange range,
        double incrementKg
    ) {
        if (incrementKg <= 0 || lastTopSetKg <= 0) {
            return Math.max(0.0, lastTopSetKg);
        }
        return switch (trend) {
            case DECLINING -> roundDownStep(lastTopSetKg * 0.95, incrementKg, lastTopSetKg);
            case GAINING, INSUFFICIENT, PLATEAU -> {
                boolean earnedJump = lastTopSetReps >= range.max() && (lastRpe == null || lastRpe <= 8.5);
                if (earnedJump) {
                    yield Math.round((lastTopSetKg + incrementKg) / incrementKg) * incrementKg;
                }
                yield lastTopSetKg;
            }
        };
    }

    private static double roundDownStep(double targetKg, double stepKg, double previousKg) {
        double rounded = Math.round(targetKg / stepKg) * stepKg;
        // Prevent light exercises (e.g. 10 kg * 0.95 -> 9.5) from rounding back up to previousKg
        if (rounded >= previousKg && previousKg > stepKg) {
            rounded = Math.floor((previousKg - stepKg) / stepKg) * stepKg;
            if (rounded >= previousKg) {
                rounded = previousKg - stepKg;
            }
        }
        return Math.max(stepKg, rounded);
    }
}
