package com.barbellic.progression;

import com.barbellic.progression.event.TrendStatus;
import com.barbellic.progression.internal.domain.math.StrengthMath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class StrengthMathTest {

    @ParameterizedTest
    @CsvSource({
        "100.0, 1, 100.0",
        "100.0, 5, 112.5",
        "100.0, 10, 133.33",
        "80.0, 12, 115.2"
    })
    @DisplayName("brzyckiE1rm: calculates accurate e1RM across valid working rep range (1-12)")
    void brzyckiE1rm_validRange_shouldCalculateExpected(double weightKg, int reps, double expected) {
        var result = StrengthMath.brzyckiE1rm(weightKg, reps);

        assertThat(result).isPresent();
        assertThat(result.getAsDouble()).isCloseTo(expected, within(0.01));
    }

    @ParameterizedTest
    @CsvSource({
        "100.0, 0",
        "100.0, -1",
        "100.0, 13",
        "0.0, 5",
        "-20.0, 5"
    })
    @DisplayName("brzyckiE1rm: returns empty outside valid weight/rep bounds")
    void brzyckiE1rm_outOfRange_shouldReturnEmpty(double weightKg, int reps) {
        assertThat(StrengthMath.brzyckiE1rm(weightKg, reps)).isEmpty();
    }

    @Test
    @DisplayName("effectiveReps & unilateral brzyckiE1rm: halves combined unilateral reps (floor, min 1) for e1RM")
    void unilateralEffectiveRepsAndBrzyckiE1rm() {
        assertThat(StrengthMath.effectiveReps(20, true)).isEqualTo(10);
        assertThat(StrengthMath.effectiveReps(22, true)).isEqualTo(11);
        assertThat(StrengthMath.effectiveReps(23, true)).isEqualTo(11);
        assertThat(StrengthMath.effectiveReps(24, true)).isEqualTo(12);
        assertThat(StrengthMath.effectiveReps(1, true)).isEqualTo(1);
        assertThat(StrengthMath.effectiveReps(0, true)).isEqualTo(0);
        assertThat(StrengthMath.effectiveReps(20, false)).isEqualTo(20);

        assertThat(StrengthMath.brzyckiE1rm(20.0, 20, true).orElseThrow()).isCloseTo(26.67, within(0.01));
        assertThat(StrengthMath.brzyckiE1rm(22.5, 22, true).orElseThrow()).isCloseTo(31.15, within(0.01));
        assertThat(StrengthMath.brzyckiE1rm(20.0, 26, true)).isEmpty();
    }

    @Test
    @DisplayName("suggestNextWeight: increments load when top of rep range hit at RPE <= 8.5 or null")
    void suggestNextWeight_whenEarnedJump_shouldIncreaseByIncrement() {
        var range = new StrengthMath.RepRange(6, 10);

        assertThat(StrengthMath.suggestNextWeight(100.0, 10, null, TrendStatus.GAINING, range, 2.5))
            .isEqualTo(102.5);
        assertThat(StrengthMath.suggestNextWeight(100.0, 12, 8.5, TrendStatus.INSUFFICIENT, range, 2.5))
            .isEqualTo(102.5);
    }

    @Test
    @DisplayName("suggestNextWeight: holds load when RPE > 8.5 or reps below range max")
    void suggestNextWeight_whenJumpNotEarned_shouldHoldCurrentWeight() {
        var range = new StrengthMath.RepRange(6, 10);

        assertThat(StrengthMath.suggestNextWeight(100.0, 10, 9.0, TrendStatus.GAINING, range, 2.5))
            .isEqualTo(100.0);
        assertThat(StrengthMath.suggestNextWeight(100.0, 8, 7.5, TrendStatus.GAINING, range, 2.5))
            .isEqualTo(100.0);
        // Odd dumbbell increments (e.g. 44 kg) hold exact weight until earned jump
        assertThat(StrengthMath.suggestNextWeight(44.0, 8, null, TrendStatus.GAINING, new StrengthMath.RepRange(6, 12), 2.5))
            .isEqualTo(44.0);
    }

    @Test
    @DisplayName("suggestNextWeight: applies gentle ~5% backoff on DECLINING and prevents light weights rounding back up")
    void suggestNextWeight_whenDeclining_shouldDeloadProperly() {
        var range = new StrengthMath.RepRange(6, 10);

        assertThat(StrengthMath.suggestNextWeight(100.0, 8, 8.5, TrendStatus.DECLINING, range, 2.5))
            .isEqualTo(95.0);
        assertThat(StrengthMath.suggestNextWeight(120.0, 8, null, TrendStatus.DECLINING, range, 2.5))
            .isEqualTo(115.0);
        assertThat(StrengthMath.suggestNextWeight(60.0, 8, null, TrendStatus.DECLINING, range, 2.5))
            .isEqualTo(57.5);
        // 10.0 * 0.95 = 9.5; roundDownStep ensures it steps down to 7.5 instead of rounding back to 10.0
        assertThat(StrengthMath.suggestNextWeight(10.0, 8, 8.0, TrendStatus.DECLINING, range, 2.5))
            .isEqualTo(7.5);
        // Minimum clamp to one increment step
        assertThat(StrengthMath.suggestNextWeight(2.5, 8, 8.0, TrendStatus.DECLINING, range, 2.5))
            .isEqualTo(2.5);
    }

    @Test
    @DisplayName("suggestNextWeight: holds weight on PLATEAU until top of rep range is reached")
    void suggestNextWeight_whenPlateau_shouldHoldOrAdvanceAtTopReps() {
        var range = new StrengthMath.RepRange(6, 12);

        assertThat(StrengthMath.suggestNextWeight(60.0, 8, null, TrendStatus.PLATEAU, range, 2.5))
            .isEqualTo(60.0);
        assertThat(StrengthMath.suggestNextWeight(60.0, 12, null, TrendStatus.PLATEAU, range, 2.5))
            .isEqualTo(62.5);
    }

    @Test
    @DisplayName("suggestNextWeight: guards non-positive increment or weight")
    void suggestNextWeight_withInvalidInputs_shouldGuardSafely() {
        var range = new StrengthMath.RepRange(6, 10);

        assertThat(StrengthMath.suggestNextWeight(50.0, 8, null, TrendStatus.GAINING, range, 0.0))
            .isEqualTo(50.0);
        assertThat(StrengthMath.suggestNextWeight(-10.0, 8, null, TrendStatus.GAINING, range, 2.5))
            .isEqualTo(0.0);
    }
}
