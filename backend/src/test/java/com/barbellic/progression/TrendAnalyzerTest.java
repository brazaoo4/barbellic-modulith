package com.barbellic.progression;

import com.barbellic.progression.event.TrendStatus;
import com.barbellic.progression.internal.domain.math.SessionBest;
import com.barbellic.progression.internal.domain.math.TrendAnalyzer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TrendAnalyzerTest {

    private static List<SessionBest> sessionsOf(double... e1rms) {
        LocalDate base = LocalDate.of(2026, 10, 1);
        return java.util.stream.IntStream.range(0, e1rms.length)
            .mapToObj(i -> new SessionBest(base.plusDays(i * 3L), e1rms[i]))
            .toList();
    }

    @Test
    @DisplayName("classify: returns INSUFFICIENT for null, small windows, insufficient history, or zero baseline")
    void classify_insufficientInputs_shouldReturnInsufficient() {
        assertThat(TrendAnalyzer.classify(null, 5)).isEqualTo(TrendStatus.INSUFFICIENT);
        assertThat(TrendAnalyzer.classify(sessionsOf(100, 102, 104, 106), 5)).isEqualTo(TrendStatus.INSUFFICIENT);
        assertThat(TrendAnalyzer.classify(sessionsOf(100, 102), 1)).isEqualTo(TrendStatus.INSUFFICIENT);
        assertThat(TrendAnalyzer.classify(sessionsOf(0, 0, 100, 105, 110), 5)).isEqualTo(TrendStatus.INSUFFICIENT);
    }

    @Test
    @DisplayName("classify: detects GAINING when second half improves by >= 1.0%")
    void classify_gaining_shouldReturnGaining() {
        // First half avg = 100.0, middle (150) ignored, second half avg = 101.0 (+1.0%)
        assertThat(TrendAnalyzer.classify(sessionsOf(100, 100, 50, 101, 101), 5))
            .isEqualTo(TrendStatus.GAINING);
    }

    @Test
    @DisplayName("classify: detects DECLINING when second half drops by >= 1.0%")
    void classify_declining_shouldReturnDeclining() {
        // First half avg = 100.0, middle (150) ignored, second half avg = 99.0 (-1.0%)
        assertThat(TrendAnalyzer.classify(sessionsOf(100, 100, 150, 99, 99), 5))
            .isEqualTo(TrendStatus.DECLINING);
    }

    @Test
    @DisplayName("classify: detects PLATEAU within (-1.0%, +1.0%) and ignores middle session")
    void classify_plateau_shouldReturnPlateau() {
        assertThat(TrendAnalyzer.classify(sessionsOf(100, 100, 150, 100.5, 100.5), 5))
            .isEqualTo(TrendStatus.PLATEAU);
    }

    @Test
    @DisplayName("classify: uses only trailing window sessions when more than window exist")
    void classify_moreThanWindowSessions_shouldSliceTrailingWindow() {
        // Trailing 5: [100, 100, 100, 105, 105] -> GAINING (older 50s ignored)
        assertThat(TrendAnalyzer.classify(sessionsOf(50, 50, 100, 100, 100, 105, 105), 5))
            .isEqualTo(TrendStatus.GAINING);
    }
}
