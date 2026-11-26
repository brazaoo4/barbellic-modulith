package com.barbellic.progression;

import com.barbellic.progression.event.AcwrZone;
import com.barbellic.progression.event.TrendStatus;
import com.barbellic.progression.event.WorkoutAnalyzedEvent;
import com.barbellic.progression.internal.domain.ExerciseProgressionState;
import com.barbellic.progression.internal.domain.ExerciseProgressionStateId;
import com.barbellic.progression.internal.domain.ExerciseTemplate;
import com.barbellic.progression.internal.domain.Workout;
import com.barbellic.progression.internal.repository.ExerciseProgressionStateRepository;
import com.barbellic.progression.internal.repository.WorkoutRepository;
import com.barbellic.progression.internal.repository.WorkoutSetRepository;
import com.barbellic.progression.internal.service.ProgressionAnalyzer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProgressionAnalyzerTest {

    @Mock
    private WorkoutRepository workoutRepository;

    @Mock
    private WorkoutSetRepository workoutSetRepository;

    @Mock
    private ExerciseProgressionStateRepository stateRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private ProgressionAnalyzer analyzer;
    private final UUID userId = UUID.randomUUID();
    private final UUID exerciseId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        analyzer = new ProgressionAnalyzer(
            workoutRepository,
            workoutSetRepository,
            stateRepository,
            eventPublisher
        );
    }

    @Test
    @DisplayName("recomputeAndPublish: detects PR, updates state, recommends weight jump, and publishes WorkoutAnalyzedEvent")
    void recomputeAndPublish_withNewPr_shouldUpdateStateAndPublishEvent() {
        Workout workout = new Workout(userId, "w_1", "Heavy Push", Instant.parse("2026-11-22T10:00:00Z"), null);
        ReflectionTestUtils.setField(workout, "id", UUID.randomUUID());
        workout.setTotalVolumeKg(new BigDecimal("4500.00"));

        ExerciseTemplate template = new ExerciseTemplate(userId, "tpl_bench", "tpl_bench", "Bench Press");
        ReflectionTestUtils.setField(template, "id", exerciseId);

        var stateId = new ExerciseProgressionStateId(userId, exerciseId);
        var existingState = new ExerciseProgressionState(stateId, new BigDecimal("100.00"), TrendStatus.PLATEAU, new BigDecimal("90.00"));
        when(stateRepository.findById(stateId)).thenReturn(Optional.of(existingState));
        when(workoutSetRepository.findMaxNonAnomalousE1rm(userId, exerciseId))
            .thenReturn(Optional.of(new BigDecimal("112.50")));

        // DB returns newest -> oldest; analyzer reverses to oldest -> newest (100, 100, 105, 110, 112.5 => GAINING)
        when(workoutSetRepository.findRecentNonAnomalousSessionBests(userId, exerciseId, 5))
            .thenReturn(List.of(
                sessionBest("2026-11-22T10:00:00Z", "112.50"),
                sessionBest("2026-11-19T10:00:00Z", "110.00"),
                sessionBest("2026-11-16T10:00:00Z", "105.00"),
                sessionBest("2026-11-13T10:00:00Z", "100.00"),
                sessionBest("2026-11-10T10:00:00Z", "100.00")
            ));

        when(workoutSetRepository.findLatestNonAnomalousTopSet(userId, exerciseId))
            .thenReturn(Optional.of(topSet("100.00", 12, "8.0")));
        when(workoutRepository.findFirstWorkoutStartedAt(userId))
            .thenReturn(Optional.of(workout.getStartedAt()));
        when(workoutRepository.findDailyVolumesSince(eq(userId), any()))
            .thenReturn(List.of(dailyVolume(workout.getStartedAt(), workout.getTotalVolumeKg())));

        analyzer.recomputeAndPublish(
            workout,
            Map.of(exerciseId, template),
            Map.of(exerciseId, 112.50),
            List.of()
        );

        assertThat(existingState.getBestE1rmKg()).isEqualByComparingTo("112.50");
        assertThat(existingState.getTrendStatus()).isEqualTo(TrendStatus.GAINING);
        assertThat(existingState.getSuggestedNextWeightKg()).isEqualByComparingTo("102.50");
        verify(stateRepository).save(existingState);

        ArgumentCaptor<WorkoutAnalyzedEvent> eventCaptor = ArgumentCaptor.forClass(WorkoutAnalyzedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());

        WorkoutAnalyzedEvent published = eventCaptor.getValue();
        assertThat(published.userId()).isEqualTo(userId);
        assertThat(published.workoutStartedAt()).isEqualTo(Instant.parse("2026-11-22T10:00:00Z"));
        assertThat(published.acwrZone()).isEqualTo(AcwrZone.INSUFFICIENT_DATA);
        assertThat(published.exercises()).singleElement().satisfies(insight -> {
            assertThat(insight.newPersonalRecord()).isTrue();
            assertThat(insight.bestE1rmKg()).isEqualTo(112.50);
            assertThat(insight.trend()).isEqualTo(TrendStatus.GAINING);
            assertThat(insight.suggestedNextWeightKg()).isEqualTo(102.50);
        });
    }

    @Test
    @DisplayName("recomputeExercise: when current session is flagged anomalous (null sessionBest), preserves bestE1rmKg without PR")
    void recomputeExercise_anomalousSession_shouldNotTriggerPr() {
        var stateId = new ExerciseProgressionStateId(userId, exerciseId);
        var existingState = new ExerciseProgressionState(stateId, new BigDecimal("50.00"), TrendStatus.PLATEAU, new BigDecimal("40.00"));
        when(stateRepository.findById(stateId)).thenReturn(Optional.of(existingState));
        when(workoutSetRepository.findMaxNonAnomalousE1rm(userId, exerciseId))
            .thenReturn(Optional.of(new BigDecimal("50.00")));
        when(workoutSetRepository.findRecentNonAnomalousSessionBests(userId, exerciseId, 5))
            .thenReturn(List.of());
        when(workoutSetRepository.findLatestNonAnomalousTopSet(userId, exerciseId))
            .thenReturn(Optional.empty());

        var insight = analyzer.recomputeExercise(userId, exerciseId, "Cable Lateral Raise", null);

        assertThat(insight.newPersonalRecord()).isFalse();
        assertThat(insight.bestE1rmKg()).isEqualTo(50.00);
        assertThat(existingState.getBestE1rmKg()).isEqualByComparingTo("50.00");
    }

    private static WorkoutSetRepository.SessionBestProjection sessionBest(String instant, String e1rm) {
        return new WorkoutSetRepository.SessionBestProjection() {
            @Override
            public Instant getStartedAt() {
                return Instant.parse(instant);
            }

            @Override
            public BigDecimal getSessionBest() {
                return new BigDecimal(e1rm);
            }
        };
    }

    private static WorkoutSetRepository.TopSetProjection topSet(String weightKg, int reps, String rpe) {
        return new WorkoutSetRepository.TopSetProjection() {
            @Override
            public BigDecimal getWeightKg() {
                return new BigDecimal(weightKg);
            }

            @Override
            public Integer getReps() {
                return reps;
            }

            @Override
            public BigDecimal getRpe() {
                return new BigDecimal(rpe);
            }
        };
    }

    private static WorkoutRepository.DailyVolumeProjection dailyVolume(Instant startedAt, BigDecimal totalVolumeKg) {
        return new WorkoutRepository.DailyVolumeProjection() {
            @Override
            public Instant getStartedAt() {
                return startedAt;
            }

            @Override
            public BigDecimal getTotalVolumeKg() {
                return totalVolumeKg;
            }
        };
    }
}
