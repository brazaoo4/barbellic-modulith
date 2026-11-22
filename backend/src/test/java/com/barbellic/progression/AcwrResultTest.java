package com.barbellic.progression;

import com.barbellic.progression.event.AcwrZone;
import com.barbellic.progression.internal.domain.math.AcwrResult;
import com.barbellic.progression.internal.domain.math.DailyLoad;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AcwrResultTest {

    private final LocalDate today = LocalDate.of(2026, 11, 22);

    @Test
    @DisplayName("compute: returns INSUFFICIENT_DATA when firstWorkoutDate is null or < 28 days old")
    void compute_insufficientHistory_shouldReturnInsufficientData() {
        var loads = List.of(new DailyLoad(today, 2000.0));

        assertThat(AcwrResult.compute(loads, today, null).zone()).isEqualTo(AcwrZone.INSUFFICIENT_DATA);
        assertThat(AcwrResult.compute(loads, today, today.minusDays(26)).zone())
            .isEqualTo(AcwrZone.INSUFFICIENT_DATA);
    }

    @Test
    @DisplayName("compute: returns INSUFFICIENT_DATA when chronic load over last 28 days is zero")
    void compute_zeroChronicLoad_shouldReturnInsufficientData() {
        var loads = List.of(new DailyLoad(today.minusDays(40), 5000.0));

        AcwrResult result = AcwrResult.compute(loads, today, today.minusDays(40));

        assertThat(result.zone()).isEqualTo(AcwrZone.INSUFFICIENT_DATA);
        assertThat(result.chronicWeeklyLoad()).isEqualTo(0.0);
    }

    @ParameterizedTest
    @CsvSource({
        "600.0,  3400.0, 0.6, UNDERTRAINED",
        "1000.0, 4000.0, 0.8, SWEET_SPOT",
        "1300.0, 2700.0, 1.3, SWEET_SPOT",
        "1400.0, 2600.0, 1.4, CAUTION",
        "1500.0, 2500.0, 1.5, CAUTION",
        "2000.0, 2000.0, 2.0, DANGER"
    })
    @DisplayName("compute: classifies ACWR zones accurately and ignores dates outside 28-day window")
    void compute_zoneThresholds_shouldClassifyCorrectly(
        double acuteLoad,
        double prior21DayLoad,
        double expectedRatio,
        AcwrZone expectedZone
    ) {
        var loads = List.of(
            new DailyLoad(today.minusDays(28), 99999.0), // outside 28-day window -> ignored
            new DailyLoad(today.plusDays(1), 99999.0),   // future date -> ignored
            new DailyLoad(today.minusDays(14), prior21DayLoad),
            new DailyLoad(today.minusDays(6), acuteLoad / 2.0),
            new DailyLoad(today, acuteLoad / 2.0)
        );

        AcwrResult result = AcwrResult.compute(loads, today, today.minusDays(27));

        assertThat(result.acuteLoad()).isCloseTo(acuteLoad, within(0.01));
        assertThat(result.chronicWeeklyLoad()).isCloseTo((acuteLoad + prior21DayLoad) / 4.0, within(0.01));
        assertThat(result.ratio()).isCloseTo(expectedRatio, within(0.01));
        assertThat(result.zone()).isEqualTo(expectedZone);
    }
}
