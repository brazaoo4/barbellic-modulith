package com.barbellic.progression;

import com.barbellic.progression.event.AcwrZone;
import com.barbellic.progression.internal.domain.math.AcwrResult;
import com.barbellic.progression.internal.domain.math.DailyLoad;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.util.ArrayList;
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
    @DisplayName("compute: returns INSUFFICIENT_DATA when chronic load is zero or fewer than 2 active weeks exist")
    void compute_zeroOrSingleWeekLoad_shouldReturnInsufficientData() {
        var expiredHistory = List.of(new DailyLoad(today.minusDays(60), 5000.0));
        AcwrResult zeroResult = AcwrResult.compute(expiredHistory, today, today.minusDays(60));
        assertThat(zeroResult.zone()).isEqualTo(AcwrZone.INSUFFICIENT_DATA);
        assertThat(zeroResult.chronicWeeklyLoad()).isEqualTo(0.0);

        // Long layoff (7 idle weeks) + 1 comeback week should build baseline rather than spiking to Overload
        var singleActiveWeek = List.of(new DailyLoad(today.minusDays(1), 6000.0));
        AcwrResult comebackResult = AcwrResult.compute(singleActiveWeek, today, today.minusDays(70));
        assertThat(comebackResult.zone()).isEqualTo(AcwrZone.INSUFFICIENT_DATA);
        assertThat(comebackResult.acuteLoad()).isEqualTo(6000.0);
    }

    @ParameterizedTest
    @CsvSource({
        "4200.0,  7400.0, 0.6, UNDERTRAINED",
        "5600.0,  7200.0, 0.8, SWEET_SPOT",
        "9100.0,  6700.0, 1.3, SWEET_SPOT",
        "9800.0,  6600.0, 1.4, CAUTION",
        "10500.0, 6500.0, 1.5, CAUTION",
        "14000.0, 6000.0, 2.0, DANGER"
    })
    @DisplayName("compute: classifies ACWR zones accurately over 8-week consistent history and ignores dates outside 56-day window")
    void compute_zoneThresholds_shouldClassifyCorrectly(
        double acuteLoad,
        double weeklyPriorLoad,
        double expectedRatio,
        AcwrZone expectedZone
    ) {
        List<DailyLoad> loads = new ArrayList<>();
        loads.add(new DailyLoad(today.minusDays(56), 99999.0)); // outside 56-day window -> ignored
        loads.add(new DailyLoad(today.plusDays(1), 99999.0));   // future date -> ignored
        for (int week = 1; week < 8; week++) {
            loads.add(new DailyLoad(today.minusDays(week * 7L), weeklyPriorLoad));
        }
        loads.add(new DailyLoad(today.minusDays(6), acuteLoad / 2.0));
        loads.add(new DailyLoad(today, acuteLoad / 2.0));

        AcwrResult result = AcwrResult.compute(loads, today, today.minusDays(55));

        double expectedChronic = (acuteLoad + (7.0 * weeklyPriorLoad)) / 8.0;
        assertThat(result.acuteLoad()).isCloseTo(acuteLoad, within(0.01));
        assertThat(result.chronicWeeklyLoad()).isCloseTo(expectedChronic, within(0.01));
        assertThat(result.ratio()).isCloseTo(expectedRatio, within(0.01));
        assertThat(result.zone()).isEqualTo(expectedZone);
    }

    @Test
    @DisplayName("compute: scales window between 4 and 8 weeks for 28-55 day history")
    void compute_partialWindowHistory_scalesWindowWeeks() {
        List<DailyLoad> loads = new ArrayList<>();
        // 4 weeks (28 days) of consistent 5000/wk -> ratio 1.0 SWEET_SPOT
        for (int week = 0; week < 4; week++) {
            loads.add(new DailyLoad(today.minusDays(week * 7L + 1), 5000.0));
        }
        AcwrResult result = AcwrResult.compute(loads, today, today.minusDays(27));
        assertThat(result.chronicWeeklyLoad()).isCloseTo(5000.0, within(0.01));
        assertThat(result.ratio()).isCloseTo(1.0, within(0.01));
        assertThat(result.zone()).isEqualTo(AcwrZone.SWEET_SPOT);
    }

    @Test
    @DisplayName("compute: damps rest weeks so normal comeback volume stays safe while 2x spike still warns")
    void compute_intermittentWeeks_preventsFalseOverloadSpike() {
        // User trained ~10k/wk in weeks 2, 4, 5, 6, 7 and rested in weeks 1 and 3; trained 10k this week.
        List<DailyLoad> normalComeback = List.of(
            new DailyLoad(today.minusDays(1), 10000.0),   // week 0 (acute)
            new DailyLoad(today.minusDays(15), 10000.0),  // week 2
            new DailyLoad(today.minusDays(29), 10000.0),  // week 4
            new DailyLoad(today.minusDays(36), 10000.0),  // week 5
            new DailyLoad(today.minusDays(43), 10000.0),  // week 6
            new DailyLoad(today.minusDays(50), 10000.0)   // week 7
        );
        AcwrResult steady = AcwrResult.compute(normalComeback, today, today.minusDays(60));
        assertThat(steady.ratio()).isLessThanOrEqualTo(1.3);
        assertThat(steady.zone()).isEqualTo(AcwrZone.SWEET_SPOT);

        // Doubling usual volume (20k vs ~10k norm) still triggers DANGER overload
        List<DailyLoad> genuineSpike = new ArrayList<>(normalComeback);
        genuineSpike.add(new DailyLoad(today, 10000.0));
        AcwrResult overload = AcwrResult.compute(genuineSpike, today, today.minusDays(60));
        assertThat(overload.ratio()).isGreaterThan(1.5);
        assertThat(overload.zone()).isEqualTo(AcwrZone.DANGER);
    }
}
