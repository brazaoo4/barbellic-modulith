package com.barbellic.progression;

import com.barbellic.ingestion.event.SetType;
import com.barbellic.ingestion.event.WorkoutSyncedEvent;
import com.barbellic.progression.event.WorkoutAnalyzedEvent;
import com.barbellic.progression.internal.domain.ExerciseTemplate;
import com.barbellic.progression.internal.domain.Workout;
import com.barbellic.progression.internal.domain.WorkoutSet;
import com.barbellic.progression.internal.repository.ExerciseTemplateRepository;
import com.barbellic.progression.internal.repository.WorkoutRepository;
import com.barbellic.progression.internal.service.PlateauAnalyzer;
import com.barbellic.progression.internal.service.ProgressionAnalyzer;
import com.barbellic.progression.internal.service.WorkoutIngestionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WorkoutIngestionServiceTest {

    @Mock
    private WorkoutRepository workoutRepository;

    @Mock
    private ExerciseTemplateRepository templateRepository;

    @Mock
    private PlateauAnalyzer plateauAnalyzer;

    @Mock
    private ProgressionAnalyzer progressionAnalyzer;

    @Mock
    private StringRedisTemplate redisTemplate;

    private WorkoutIngestionService ingestionService;
    private final UUID userId = UUID.randomUUID();
    private final UUID benchId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        ingestionService = new WorkoutIngestionService(
            workoutRepository,
            templateRepository,
            plateauAnalyzer,
            progressionAnalyzer,
            redisTemplate
        );
    }

    @Test
    @DisplayName("upsert: replaying same event twice replaces sets idempotently without duplicating")
    void upsert_replayingSameEventTwice_shouldNotDuplicateSets() {
        AtomicReference<Workout> storedWorkout = new AtomicReference<>();
        when(workoutRepository.findByUserIdAndHevyWorkoutId(userId, "w_1"))
            .thenAnswer(_ -> Optional.ofNullable(storedWorkout.get()));
        when(workoutRepository.saveAndFlush(any(Workout.class))).thenAnswer(inv -> {
            Workout w = inv.getArgument(0);
            if (w.getId() == null) {
                ReflectionTestUtils.setField(w, "id", UUID.randomUUID());
            }
            storedWorkout.set(w);
            return w;
        });

        ExerciseTemplate template = new ExerciseTemplate(userId, "tpl_bench", "tpl_bench", "Bench Press");
        ReflectionTestUtils.setField(template, "id", benchId);
        when(templateRepository.findByUserIdAndExerciseKey(userId, "tpl_bench")).thenReturn(Optional.of(template));
        when(plateauAnalyzer.assessSession(any(), any(), any(), any(), any(), anyDouble())).thenReturn(Optional.empty());

        var event = new WorkoutSyncedEvent(
            userId,
            "w_1",
            "Push Day",
            Instant.parse("2026-11-20T10:00:00Z"),
            Instant.parse("2026-11-20T11:00:00Z"),
            List.of(
                new WorkoutSyncedEvent.SetData(0, "Bench Press", "tpl_bench", 0, SetType.NORMAL, 100.0, 5, 8.5, null, null),
                new WorkoutSyncedEvent.SetData(0, "Bench Press", "tpl_bench", 1, SetType.NORMAL, 100.0, 5, 9.0, null, null)
            )
        );

        ingestionService.upsert(event);
        ingestionService.upsert(event);

        assertThat(storedWorkout.get()).isNotNull();
        assertThat(storedWorkout.get().getSets()).hasSize(2);
        verify(redisTemplate, times(2)).delete("cache:dashboard:" + userId);
    }

    @Test
    @DisplayName("upsert: corrected weight replaces old sets, updates e1RM/volume, and evicts dashboard cache")
    void upsert_correctedWeight_shouldReplaceSetsAndRecalculate() {
        AtomicReference<Workout> storedWorkout = new AtomicReference<>();
        when(workoutRepository.findByUserIdAndHevyWorkoutId(userId, "w_1"))
            .thenAnswer(_ -> Optional.ofNullable(storedWorkout.get()));
        when(workoutRepository.saveAndFlush(any(Workout.class))).thenAnswer(inv -> {
            Workout w = inv.getArgument(0);
            if (w.getId() == null) {
                ReflectionTestUtils.setField(w, "id", UUID.randomUUID());
            }
            storedWorkout.set(w);
            return w;
        });

        ExerciseTemplate template = new ExerciseTemplate(userId, "tpl_bench", "tpl_bench", "Bench Press");
        ReflectionTestUtils.setField(template, "id", benchId);
        when(templateRepository.findByUserIdAndExerciseKey(userId, "tpl_bench")).thenReturn(Optional.of(template));
        when(plateauAnalyzer.assessSession(any(), any(), any(), any(), any(), anyDouble())).thenReturn(Optional.empty());

        var initialEvent = new WorkoutSyncedEvent(
            userId, "w_1", "Push Day",
            Instant.parse("2026-11-20T10:00:00Z"), null,
            List.of(new WorkoutSyncedEvent.SetData(0, "Bench Press", "tpl_bench", 0, SetType.NORMAL, 80.0, 5, 8.0, null, null))
        );
        var editedEvent = new WorkoutSyncedEvent(
            userId, "w_1", "Push Day",
            Instant.parse("2026-11-20T10:00:00Z"), null,
            List.of(new WorkoutSyncedEvent.SetData(0, "Bench Press", "tpl_bench", 0, SetType.NORMAL, 85.0, 5, 8.5, null, null))
        );

        ingestionService.upsert(initialEvent);
        ingestionService.upsert(editedEvent);

        WorkoutSet updatedSet = storedWorkout.get().getSets().getFirst();
        assertThat(storedWorkout.get().getSets()).hasSize(1);
        assertThat(updatedSet.getWeightKg()).isEqualByComparingTo("85.0");
        assertThat(updatedSet.getCalculatedE1rm()).isEqualByComparingTo("95.63");
        assertThat(storedWorkout.get().getTotalVolumeKg()).isEqualByComparingTo("425.0");
    }

    @Test
    @DisplayName("upsert: excludes WARMUP from e1RM/volume, uses top NORMAL/FAILURE set for outlier check, and emits single AnomalyFlag")
    @SuppressWarnings("unchecked")
    void upsert_outlierDetected_shouldFlagWorkingSetsAndEmitOneAnomalyFlag() {
        when(workoutRepository.findByUserIdAndHevyWorkoutId(userId, "w_outlier")).thenReturn(Optional.empty());
        when(workoutRepository.saveAndFlush(any(Workout.class))).thenAnswer(inv -> inv.getArgument(0));

        ExerciseTemplate template = new ExerciseTemplate(userId, "tpl_cable", "tpl_cable", "Cable Lateral Raise");
        ReflectionTestUtils.setField(template, "id", benchId);
        when(templateRepository.findByUserIdAndExerciseKey(userId, "tpl_cable")).thenReturn(Optional.of(template));

        // Top NORMAL set: 80.0 x 1 -> e1RM = 80.0 (DROPSET 50 x 10 = 66.67 must NOT override top set)
        when(plateauAnalyzer.assessSession(eq(userId), eq(benchId), eq("w_outlier"), eq("tpl_cable"), any(), eq(80.0)))
            .thenReturn(Optional.of(new PlateauAnalyzer.AnomalyAssessment(true, 50.0, 60.0)));

        var event = new WorkoutSyncedEvent(
            userId, "w_outlier", "Travel Gym",
            Instant.parse("2026-11-21T10:00:00Z"), null,
            List.of(
                new WorkoutSyncedEvent.SetData(0, "Cable Lateral Raise", "tpl_cable", 0, SetType.WARMUP, 20.0, 10, null, null, null),
                new WorkoutSyncedEvent.SetData(0, "Cable Lateral Raise", "tpl_cable", 1, SetType.NORMAL, 80.0, 1, 9.0, null, null),
                new WorkoutSyncedEvent.SetData(0, "Cable Lateral Raise", "tpl_cable", 2, SetType.NORMAL, 70.0, 5, 8.5, null, null),
                new WorkoutSyncedEvent.SetData(0, "Cable Lateral Raise", "tpl_cable", 3, SetType.DROPSET, 50.0, 10, 10.0, null, null)
            )
        );

        ingestionService.upsert(event);

        ArgumentCaptor<Workout> workoutCaptor = ArgumentCaptor.forClass(Workout.class);
        ArgumentCaptor<Map<UUID, Double>> bestMapCaptor = ArgumentCaptor.forClass(Map.class);
        ArgumentCaptor<List<WorkoutAnalyzedEvent.AnomalyFlag>> flagsCaptor = ArgumentCaptor.forClass(List.class);

        verify(progressionAnalyzer).recomputeAndPublish(
            workoutCaptor.capture(),
            any(),
            bestMapCaptor.capture(),
            flagsCaptor.capture()
        );

        List<WorkoutSet> sets = workoutCaptor.getValue().getSets();
        // Warmup excluded from e1RM, volume, and anomaly flagging
        assertThat(sets.get(0).getCalculatedE1rm()).isNull();
        assertThat(sets.get(0).isAnomaly()).isFalse();
        // All non-warmup sets of anomalous exercise flagged
        assertThat(sets.get(1).isAnomaly()).isTrue();
        assertThat(sets.get(2).isAnomaly()).isTrue();
        assertThat(sets.get(3).isAnomaly()).isTrue();
        // Anomalous exercise sets are excluded from workout totalVolumeKg
        assertThat(workoutCaptor.getValue().getTotalVolumeKg()).isEqualByComparingTo("0.00");
        // No non-anomalous best recorded for this exercise, and exactly ONE AnomalyFlag emitted
        assertThat(bestMapCaptor.getValue()).doesNotContainKey(benchId);
        assertThat(flagsCaptor.getValue()).singleElement().satisfies(flag -> {
            assertThat(flag.exerciseId()).isEqualTo(benchId);
            assertThat(flag.calculatedE1rm()).isEqualTo(80.0);
            assertThat(flag.baselineMedianE1rm()).isEqualTo(50.0);
        });
    }

    @Test
    @DisplayName("upsert: excludes high-rep (>12 reps, null e1RM) anomalous working sets and preserves clean exercise volume")
    void upsert_mixedCleanAndHighRepAnomalousSets_shouldExcludeOnlyAnomalousVolume() {
        UUID cableId = UUID.randomUUID();
        when(workoutRepository.findByUserIdAndHevyWorkoutId(userId, "w_mixed")).thenReturn(Optional.empty());
        when(workoutRepository.saveAndFlush(any(Workout.class))).thenAnswer(inv -> inv.getArgument(0));

        ExerciseTemplate benchTemplate = new ExerciseTemplate(userId, "tpl_bench", "tpl_bench", "Bench Press");
        ReflectionTestUtils.setField(benchTemplate, "id", benchId);
        ExerciseTemplate cableTemplate = new ExerciseTemplate(userId, "tpl_cable", "tpl_cable", "Cable Fly");
        ReflectionTestUtils.setField(cableTemplate, "id", cableId);

        when(templateRepository.findByUserIdAndExerciseKey(userId, "tpl_bench")).thenReturn(Optional.of(benchTemplate));
        when(templateRepository.findByUserIdAndExerciseKey(userId, "tpl_cable")).thenReturn(Optional.of(cableTemplate));

        when(plateauAnalyzer.assessSession(eq(userId), eq(benchId), eq("w_mixed"), eq("tpl_bench"), any(), anyDouble()))
            .thenReturn(Optional.empty());
        when(plateauAnalyzer.assessSession(eq(userId), eq(cableId), eq("w_mixed"), eq("tpl_cable"), any(), anyDouble()))
            .thenReturn(Optional.of(new PlateauAnalyzer.AnomalyAssessment(true, 40.0, 50.0)));

        var event = new WorkoutSyncedEvent(
            userId, "w_mixed", "Push Mix",
            Instant.parse("2026-11-22T10:00:00Z"), null,
            List.of(
                new WorkoutSyncedEvent.SetData(0, "Bench Press", "tpl_bench", 0, SetType.NORMAL, 100.0, 5, 8.5, null, null),
                new WorkoutSyncedEvent.SetData(1, "Cable Fly", "tpl_cable", 0, SetType.NORMAL, 60.0, 10, 9.0, null, null),
                new WorkoutSyncedEvent.SetData(1, "Cable Fly", "tpl_cable", 1, SetType.NORMAL, 50.0, 15, 9.5, null, null) // reps > 12 => e1RM null
            )
        );

        ingestionService.upsert(event);

        ArgumentCaptor<Workout> workoutCaptor = ArgumentCaptor.forClass(Workout.class);
        verify(progressionAnalyzer).recomputeAndPublish(workoutCaptor.capture(), any(), any(), any());

        List<WorkoutSet> sets = workoutCaptor.getValue().getSets();
        assertThat(sets.get(0).isAnomaly()).isFalse();
        assertThat(sets.get(1).isAnomaly()).isTrue();
        assertThat(sets.get(2).getCalculatedE1rm()).isNull();
        assertThat(sets.get(2).isAnomaly()).isTrue();
        assertThat(workoutCaptor.getValue().getTotalVolumeKg()).isEqualByComparingTo("500.00");
    }

    @Test
    @DisplayName("upsert: CONFIRMED_ANOMALY user override flags sets without emitting duplicate AnomalyFlag")
    @SuppressWarnings("unchecked")
    void upsert_userConfirmedAnomaly_shouldFlagSetsWithoutEmittingEventFlag() {
        when(workoutRepository.findByUserIdAndHevyWorkoutId(userId, "w_confirmed")).thenReturn(Optional.empty());
        when(workoutRepository.saveAndFlush(any(Workout.class))).thenAnswer(inv -> inv.getArgument(0));

        ExerciseTemplate template = new ExerciseTemplate(userId, "tpl_cable", "tpl_cable", "Cable Lateral Raise");
        ReflectionTestUtils.setField(template, "id", benchId);
        when(templateRepository.findByUserIdAndExerciseKey(userId, "tpl_cable")).thenReturn(Optional.of(template));

        when(plateauAnalyzer.assessSession(eq(userId), eq(benchId), eq("w_confirmed"), eq("tpl_cable"), any(), eq(80.0)))
            .thenReturn(Optional.of(new PlateauAnalyzer.AnomalyAssessment(true, 0.0, 0.0, true)));

        var event = new WorkoutSyncedEvent(
            userId, "w_confirmed", "Edited Workout",
            Instant.parse("2026-11-21T10:00:00Z"), null,
            List.of(new WorkoutSyncedEvent.SetData(0, "Cable Lateral Raise", "tpl_cable", 0, SetType.NORMAL, 80.0, 1, 9.0, null, null))
        );

        ingestionService.upsert(event);

        ArgumentCaptor<Workout> workoutCaptor = ArgumentCaptor.forClass(Workout.class);
        ArgumentCaptor<List<WorkoutAnalyzedEvent.AnomalyFlag>> flagsCaptor = ArgumentCaptor.forClass(List.class);
        verify(progressionAnalyzer).recomputeAndPublish(workoutCaptor.capture(), any(), any(), flagsCaptor.capture());

        assertThat(workoutCaptor.getValue().getSets()).singleElement().satisfies(ws -> assertThat(ws.isAnomaly()).isTrue());
        assertThat(flagsCaptor.getValue()).isEmpty();
    }

    @Test
    @DisplayName("upsert: unilateral exercise halves reps for e1RM while preserving total logged volume")
    void upsert_unilateralExercise_halvesRepsForE1rmAndPreservesVolume() {
        when(workoutRepository.findByUserIdAndHevyWorkoutId(userId, "w_unilat")).thenReturn(Optional.empty());
        when(workoutRepository.saveAndFlush(any(Workout.class))).thenAnswer(inv -> inv.getArgument(0));

        ExerciseTemplate template = new ExerciseTemplate(userId, "tpl_curls", "tpl_curls", "Standing Leg Curls");
        template.setUnilateral(true);
        ReflectionTestUtils.setField(template, "id", benchId);
        when(templateRepository.findByUserIdAndExerciseKey(userId, "tpl_curls")).thenReturn(Optional.of(template));
        when(plateauAnalyzer.assessSession(any(), any(), any(), any(), any(), anyDouble())).thenReturn(Optional.empty());

        var event = new WorkoutSyncedEvent(
            userId,
            "w_unilat",
            "Lower",
            Instant.parse("2026-11-22T10:00:00Z"),
            null,
            List.of(new WorkoutSyncedEvent.SetData(0, "Standing Leg Curls", "tpl_curls", 0, SetType.NORMAL, 20.0, 20, null, null, null))
        );

        ingestionService.upsert(event);

        ArgumentCaptor<Workout> workoutCaptor = ArgumentCaptor.forClass(Workout.class);
        verify(progressionAnalyzer).recomputeAndPublish(workoutCaptor.capture(), any(), any(), any());

        WorkoutSet savedSet = workoutCaptor.getValue().getSets().getFirst();
        assertThat(savedSet.getReps()).isEqualTo(20);
        assertThat(savedSet.getCalculatedE1rm()).isEqualByComparingTo("26.67");
        assertThat(workoutCaptor.getValue().getTotalVolumeKg()).isEqualByComparingTo("400.00");
    }
}
