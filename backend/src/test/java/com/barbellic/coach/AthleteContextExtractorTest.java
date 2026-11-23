package com.barbellic.coach;

import com.barbellic.coach.internal.domain.AthleteContextExtractor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

public class AthleteContextExtractorTest {

    @ParameterizedTest
    @CsvSource({
        "'Slept 5.5 hours, fatigue 8/10', 5.5, 8",
        "'Got 7h sleep and energy 9/10 today', 7.0, 2",
        "'6.5 hrs of sleep, completely exhausted', 6.5, 9",
        "'Rested well, 8 hours sleep, fresh!', 8.0, 2"
    })
    @DisplayName("extract: parses sleep hours and fatigue/energy scores deterministically")
    void extract_sleepAndFatigue(String text, double expectedSleep, int expectedFatigue) {
        var signals = AthleteContextExtractor.extract(text);
        assertThat(signals.sleepHours()).isEqualTo(expectedSleep);
        assertThat(signals.fatigueScore()).isEqualTo(expectedFatigue);
    }

    @Test
    @DisplayName("extract: detects multi-word pain regions only when discomfort indicator is present")
    void extract_painLocations_requiresDiscomfortIndicator() {
        var injured = AthleteContextExtractor.extract("Lower back feels tight and left shoulder hurts");
        assertThat(injured.painLocations()).containsExactly("lower back", "shoulder");

        var falsePositiveFree = AthleteContextExtractor.extract("Back squat and chest fly felt awesome today!");
        assertThat(falsePositiveFree.painLocations()).isEmpty();
    }

    @Test
    @DisplayName("extract: ignores out-of-range sleep hours above 24h")
    void extract_invalidSleepHours_returnsNull() {
        var signals = AthleteContextExtractor.extract("Slept 35 hours");
        assertThat(signals.sleepHours()).isNull();
    }
}
