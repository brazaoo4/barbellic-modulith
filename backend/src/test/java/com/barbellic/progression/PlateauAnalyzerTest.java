package com.barbellic.progression;

import com.barbellic.progression.internal.domain.AnomalyResolution;
import com.barbellic.progression.internal.domain.WorkoutAnomalyOverride;
import com.barbellic.progression.internal.domain.WorkoutAnomalyOverrideId;
import com.barbellic.progression.internal.repository.WorkoutAnomalyOverrideRepository;
import com.barbellic.progression.internal.repository.WorkoutSetRepository;
import com.barbellic.progression.internal.service.PlateauAnalyzer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlateauAnalyzerTest {

    @Mock
    private WorkoutSetRepository workoutSetRepository;

    @Mock
    private WorkoutAnomalyOverrideRepository overrideRepository;

    private PlateauAnalyzer plateauAnalyzer;
    private final UUID userId = UUID.randomUUID();
    private final UUID exerciseId = UUID.randomUUID();
    private final Instant now = Instant.parse("2026-11-22T12:00:00Z");

    @BeforeEach
    void setUp() {
        plateauAnalyzer = new PlateauAnalyzer(workoutSetRepository, overrideRepository);
    }

    @Test
    @DisplayName("assessSession: returns empty when sessionTopE1rm <= 0")
    void assessSession_nonPositiveE1rm_shouldReturnEmpty() {
        assertThat(plateauAnalyzer.assessSession(userId, exerciseId, "w_1", "ex_1", now, 0.0)).isEmpty();
        verifyNoInteractions(overrideRepository, workoutSetRepository);
    }

    @Test
    @DisplayName("assessSession: respects CONFIRMED_REAL override and skips baseline query")
    void assessSession_confirmedRealOverride_shouldReturnEmpty() {
        var overrideId = new WorkoutAnomalyOverrideId(userId, "w_1", "ex_1");
        when(overrideRepository.findById(overrideId))
            .thenReturn(Optional.of(new WorkoutAnomalyOverride(overrideId, AnomalyResolution.CONFIRMED_REAL)));

        assertThat(plateauAnalyzer.assessSession(userId, exerciseId, "w_1", "ex_1", now, 80.0)).isEmpty();
        verifyNoInteractions(workoutSetRepository);
    }

    @Test
    @DisplayName("assessSession: preserves CONFIRMED_ANOMALY override across re-syncs")
    void assessSession_confirmedAnomalyOverride_shouldReturnAnomaly() {
        var overrideId = new WorkoutAnomalyOverrideId(userId, "w_1", "ex_1");
        when(overrideRepository.findById(overrideId))
            .thenReturn(Optional.of(new WorkoutAnomalyOverride(overrideId, AnomalyResolution.CONFIRMED_ANOMALY)));

        var result = plateauAnalyzer.assessSession(userId, exerciseId, "w_1", "ex_1", now, 55.0);

        assertThat(result).isPresent();
        assertThat(result.get().anomaly()).isTrue();
        verifyNoInteractions(workoutSetRepository);
    }

    @Test
    @DisplayName("assessSession: returns empty when fewer than 4 baseline sessions exist")
    void assessSession_insufficientBaseline_shouldReturnEmpty() {
        when(overrideRepository.findById(new WorkoutAnomalyOverrideId(userId, "w_1", "ex_1")))
            .thenReturn(Optional.empty());
        when(workoutSetRepository.findRecentSessionBestE1rm(userId, exerciseId, now))
            .thenReturn(List.of(new BigDecimal("50.00"), new BigDecimal("52.00"), new BigDecimal("49.00")));

        assertThat(plateauAnalyzer.assessSession(userId, exerciseId, "w_1", "ex_1", now, 90.0)).isEmpty();
    }

    @Test
    @DisplayName("assessSession: flags >25% deviation from rolling median (Story 3.2 DoD: 50 kg baseline -> 80 kg)")
    void assessSession_over25PercentDeviation_shouldFlagAnomaly() {
        when(overrideRepository.findById(new WorkoutAnomalyOverrideId(userId, "w_1", "ex_1")))
            .thenReturn(Optional.empty());
        // Sorted: [48, 50, 50, 52] -> median = 50.0
        when(workoutSetRepository.findRecentSessionBestE1rm(userId, exerciseId, now))
            .thenReturn(List.of(
                new BigDecimal("52.00"),
                new BigDecimal("48.00"),
                new BigDecimal("50.00"),
                new BigDecimal("50.00")
            ));

        var result = plateauAnalyzer.assessSession(userId, exerciseId, "w_1", "ex_1", now, 80.0);

        assertThat(result).isPresent();
        assertThat(result.get().anomaly()).isTrue();
        assertThat(result.get().baselineMedianE1rm()).isCloseTo(50.0, within(0.01));
        assertThat(result.get().deviationPct()).isCloseTo(60.0, within(0.01));
    }

    @Test
    @DisplayName("assessSession: does not flag exact 25.0% boundary deviation")
    void assessSession_exact25PercentDeviation_shouldNotFlag() {
        when(overrideRepository.findById(new WorkoutAnomalyOverrideId(userId, "w_1", "ex_1")))
            .thenReturn(Optional.empty());
        when(workoutSetRepository.findRecentSessionBestE1rm(userId, exerciseId, now))
            .thenReturn(List.of(
                new BigDecimal("100.00"),
                new BigDecimal("100.00"),
                new BigDecimal("100.00"),
                new BigDecimal("100.00")
            ));

        assertThat(plateauAnalyzer.assessSession(userId, exerciseId, "w_1", "ex_1", now, 125.0)).isEmpty();
    }
}
