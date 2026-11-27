package com.barbellic.progression;

import com.barbellic.identity.AuthenticatedUser;
import com.barbellic.identity.Role;
import com.barbellic.ingestion.event.SetType;
import com.barbellic.progression.event.AcwrZone;
import com.barbellic.progression.event.TrendStatus;
import com.barbellic.progression.internal.controller.ProgressionController;
import com.barbellic.progression.internal.domain.*;
import com.barbellic.progression.internal.domain.math.AcwrResult;
import com.barbellic.progression.internal.dto.DashboardResponse;
import com.barbellic.progression.internal.repository.*;
import com.barbellic.progression.internal.service.ProgressionAnalyzer;
import com.barbellic.progression.internal.service.ProgressionDashboardService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProgressionDashboardServiceTest {

    @Mock
    private WorkoutRepository workoutRepository;

    @Mock
    private WorkoutSetRepository workoutSetRepository;

    @Mock
    private ExerciseTemplateRepository templateRepository;

    @Mock
    private ExerciseProgressionStateRepository stateRepository;

    @Mock
    private WorkoutAnomalyOverrideRepository overrideRepository;

    @Mock
    private ProgressionAnalyzer progressionAnalyzer;

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private ProgressionDashboardService dashboardService;
    private ProgressionController controller;

    private final UUID userA = UUID.randomUUID();
    private final UUID userB = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        dashboardService = new ProgressionDashboardService(
            workoutRepository,
            workoutSetRepository,
            templateRepository,
            stateRepository,
            overrideRepository,
            progressionAnalyzer,
            redisTemplate,
            objectMapper
        );
        controller = new ProgressionController(dashboardService);
    }

    @Test
    @DisplayName("getDashboard: returns deserialized Redis payload on cache hit without hitting repositories")
    void getDashboard_cacheHit_shouldReturnCachedResponse() {
        var cached = new DashboardResponse(
            12000.0,
            4,
            new AcwrResult(3000.0, 3000.0, 1.0, AcwrZone.SWEET_SPOT),
            List.of(),
            List.of()
        );
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("cache:dashboard:" + userA)).thenReturn(objectMapper.writeValueAsString(cached));

        var principal = new AuthenticatedUser(userA, "a@barbellic.io", Role.ROLE_USER);
        var response = controller.getDashboard(principal);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().totalVolumeLast30DaysKg()).isEqualTo(12000.0);
        assertThat(response.getBody().acwr().zone()).isEqualTo(AcwrZone.SWEET_SPOT);
        verifyNoInteractions(workoutRepository, stateRepository, templateRepository);
    }

    @Test
    @DisplayName("getDashboard: queries repositories on cache miss and stores response in Redis with 5m TTL")
    void getDashboard_cacheMiss_shouldQueryAndCacheResult() {
        UUID exerciseId = UUID.randomUUID();
        UUID workoutId = UUID.randomUUID();

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("cache:dashboard:" + userA)).thenReturn(null);

        WorkoutRepository.WorkoutSummaryProjection summaryProjection = new WorkoutRepository.WorkoutSummaryProjection() {
            @Override public UUID getWorkoutId() { return workoutId; }
            @Override public String getTitle() { return "Pull Day"; }
            @Override public Instant getStartedAt() { return Instant.parse("2026-11-20T10:00:00Z"); }
            @Override public Instant getEndedAt() { return null; }
            @Override public BigDecimal getTotalVolumeKg() { return new BigDecimal("5000.00"); }
            @Override public int getTotalSets() { return 1; }
            @Override public int getExerciseCount() { return 1; }
            @Override public boolean isHasAnomalies() { return false; }
        };

        when(workoutRepository.findRecentWorkoutSummariesSince(eq(userA), any()))
            .thenReturn(List.of(summaryProjection));

        var state = new ExerciseProgressionState(
            new ExerciseProgressionStateId(userA, exerciseId),
            new BigDecimal("112.50"),
            TrendStatus.GAINING,
            new BigDecimal("102.50")
        );
        ReflectionTestUtils.setField(state, "updatedAt", Instant.parse("2026-11-20T11:00:00Z"));
        when(stateRepository.findByIdUserId(userA)).thenReturn(List.of(state));

        var template = new ExerciseTemplate(userA, "tpl_row", "tpl_row", "Barbell Row");
        ReflectionTestUtils.setField(template, "id", exerciseId);
        when(templateRepository.findAllById(List.of(exerciseId))).thenReturn(List.of(template));
        when(workoutSetRepository.findLatestNonAnomalousTopSetsByUserId(userA))
            .thenReturn(List.of(new WorkoutSetRepository.LatestExerciseTopSetProjection() {
                @Override public UUID getExerciseId() { return exerciseId; }
                @Override public BigDecimal getTopWeightKg() { return new BigDecimal("95.00"); }
                @Override public Integer getTopReps() { return 6; }
            }));
        when(progressionAnalyzer.computeAcwr(userA))
            .thenReturn(new AcwrResult(5000.0, 4000.0, 1.25, AcwrZone.SWEET_SPOT));

        DashboardResponse result = dashboardService.getDashboard(userA);

        assertThat(result.totalVolumeLast30DaysKg()).isEqualTo(5000.0);
        assertThat(result.workoutsCompletedLast30Days()).isEqualTo(1);
        assertThat(result.trackedExercises()).singleElement().satisfies(ex -> {
            assertThat(ex.exerciseTitle()).isEqualTo("Barbell Row");
            assertThat(ex.bestE1rmKg()).isEqualTo(112.5);
            assertThat(ex.lastTopWeightKg()).isEqualTo(95.0);
            assertThat(ex.lastTopReps()).isEqualTo(6);
        });
        assertThat(result.recentWorkouts()).singleElement().satisfies(w -> {
            assertThat(w.title()).isEqualTo("Pull Day");
            assertThat(w.totalSets()).isEqualTo(1);
            assertThat(w.hasAnomalies()).isFalse();
        });
        verify(valueOperations).set(eq("cache:dashboard:" + userA), any(String.class), eq(Duration.ofMinutes(5)));
    }

    @Test
    @DisplayName("getDashboard: ranks frequently trained staple lifts ahead of one-off exercises and repairs legacy PLATEAU deload targets")
    void getDashboard_ranksRelevantExercisesFirstAndRefreshesPlateauTarget() {
        UUID stapleId = UUID.randomUUID();
        UUID oneOffId = UUID.randomUUID();

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("cache:dashboard:" + userA)).thenReturn(null);
        when(workoutRepository.findRecentWorkoutSummariesSince(eq(userA), any())).thenReturn(List.of());

        var oneOffState = new ExerciseProgressionState(
            new ExerciseProgressionStateId(userA, oneOffId),
            new BigDecimal("40.00"),
            TrendStatus.INSUFFICIENT,
            new BigDecimal("35.00")
        );
        ReflectionTestUtils.setField(oneOffState, "updatedAt", Instant.parse("2026-11-26T10:00:00Z"));

        // Legacy PLATEAU row had 10% deload (52.5) stored even though top set is 60 kg
        var stapleState = new ExerciseProgressionState(
            new ExerciseProgressionStateId(userA, stapleId),
            new BigDecimal("86.40"),
            TrendStatus.PLATEAU,
            new BigDecimal("52.50")
        );
        ReflectionTestUtils.setField(stapleState, "updatedAt", Instant.parse("2026-11-22T10:00:00Z"));

        when(stateRepository.findByIdUserId(userA)).thenReturn(List.of(oneOffState, stapleState));
        var oneOffTpl = new ExerciseTemplate(userA, "tpl_oneoff", "tpl_oneoff", "One-Off Curl");
        ReflectionTestUtils.setField(oneOffTpl, "id", oneOffId);
        var stapleTpl = new ExerciseTemplate(userA, "tpl_legext", "tpl_legext", "Leg Extension (Machine)");
        ReflectionTestUtils.setField(stapleTpl, "id", stapleId);
        when(templateRepository.findAllById(any())).thenReturn(List.of(oneOffTpl, stapleTpl));

        when(workoutSetRepository.findLatestNonAnomalousTopSetsByUserId(userA)).thenReturn(List.of(
            new WorkoutSetRepository.LatestExerciseTopSetProjection() {
                @Override public UUID getExerciseId() { return oneOffId; }
                @Override public BigDecimal getTopWeightKg() { return new BigDecimal("35.00"); }
                @Override public Integer getTopReps() { return 8; }
            },
            new WorkoutSetRepository.LatestExerciseTopSetProjection() {
                @Override public UUID getExerciseId() { return stapleId; }
                @Override public BigDecimal getTopWeightKg() { return new BigDecimal("60.00"); }
                @Override public Integer getTopReps() { return 8; }
            }
        ));
        when(workoutSetRepository.findExerciseActivityStatsByUserId(eq(userA), any())).thenReturn(List.of(
            new WorkoutSetRepository.ExerciseActivityProjection() {
                @Override public UUID getExerciseId() { return oneOffId; }
                @Override public int getTotalSessions() { return 1; }
                @Override public int getRecentSessions() { return 1; }
                @Override public Instant getLastPerformedAt() { return Instant.parse("2026-11-26T10:00:00Z"); }
            },
            new WorkoutSetRepository.ExerciseActivityProjection() {
                @Override public UUID getExerciseId() { return stapleId; }
                @Override public int getTotalSessions() { return 18; }
                @Override public int getRecentSessions() { return 5; }
                @Override public Instant getLastPerformedAt() { return Instant.parse("2026-11-22T10:00:00Z"); }
            }
        ));
        when(progressionAnalyzer.computeAcwr(userA))
            .thenReturn(new AcwrResult(5000.0, 4000.0, 1.25, AcwrZone.SWEET_SPOT));

        DashboardResponse result = dashboardService.getDashboard(userA);

        assertThat(result.trackedExercises()).hasSize(2);
        assertThat(result.trackedExercises().get(0).exerciseTitle()).isEqualTo("Leg Extension (Machine)");
        assertThat(result.trackedExercises().get(0).suggestedNextWeightKg()).isEqualTo(60.0);
        assertThat(result.trackedExercises().get(1).exerciseTitle()).isEqualTo("One-Off Curl");
    }

    @Test
    @DisplayName("toggleSetAnomaly: updates flag, persists CONFIRMED_REAL override, recomputes progression, and evicts cache")
    void toggleSetAnomaly_ownedSet_shouldPersistOverrideAndEvictCache() {
        UUID setId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        Workout workout = new Workout(userA, "w_99", "Leg Day", Instant.parse("2026-11-21T10:00:00Z"), null);
        WorkoutSet set = new WorkoutSet(
            workout, exerciseId, 0, 0, SetType.NORMAL,
            new BigDecimal("140.00"), 5, null, null, null, new BigDecimal("157.50"), true
        );
        WorkoutSet siblingWorkingSet = new WorkoutSet(
            workout, exerciseId, 0, 1, SetType.NORMAL,
            new BigDecimal("130.00"), 5, null, null, null, new BigDecimal("146.25"), true
        );
        WorkoutSet highRepWorkingSet = new WorkoutSet(
            workout, exerciseId, 0, 2, SetType.NORMAL,
            new BigDecimal("80.00"), 15, null, null, null, null, true
        );
        WorkoutSet warmupSet = new WorkoutSet(
            workout, exerciseId, 0, 3, SetType.WARMUP,
            new BigDecimal("60.00"), 5, null, null, null, null, false
        );
        workout.getSets().addAll(List.of(set, siblingWorkingSet, highRepWorkingSet, warmupSet));
        ReflectionTestUtils.setField(set, "id", setId);

        ExerciseTemplate template = new ExerciseTemplate(userA, "tpl_squat", "tpl_squat", "Squat");
        ReflectionTestUtils.setField(template, "id", exerciseId);

        when(workoutSetRepository.findByIdAndWorkoutUserId(setId, userA)).thenReturn(Optional.of(set));
        when(templateRepository.findById(exerciseId)).thenReturn(Optional.of(template));
        when(overrideRepository.findById(new WorkoutAnomalyOverrideId(userA, "w_99", "tpl_squat")))
            .thenReturn(Optional.empty());

        var principal = new AuthenticatedUser(userA, "a@barbellic.io", Role.ROLE_USER);
        var response = controller.toggleSetAnomaly(principal, setId, new ProgressionController.ToggleAnomalyRequest(false));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(set.isAnomaly()).isFalse();
        assertThat(siblingWorkingSet.isAnomaly()).isFalse();
        assertThat(highRepWorkingSet.isAnomaly()).isFalse();
        assertThat(warmupSet.isAnomaly()).isFalse();
        assertThat(workout.getTotalVolumeKg()).isEqualByComparingTo("2550.00");
        verify(workoutRepository).saveAndFlush(workout);

        ArgumentCaptor<WorkoutAnomalyOverride> overrideCaptor = ArgumentCaptor.forClass(WorkoutAnomalyOverride.class);
        verify(overrideRepository).save(overrideCaptor.capture());
        assertThat(overrideCaptor.getValue().getResolution()).isEqualTo(AnomalyResolution.CONFIRMED_REAL);

        verify(progressionAnalyzer).recomputeExercise(userA, exerciseId, "Squat", null, false);
        verify(redisTemplate).delete("cache:dashboard:" + userA);
    }

    @Test
    @DisplayName("toggleSetAnomaly: cross-tenant access returns 404 Not Found without leaking existence")
    void toggleSetAnomaly_otherUsersSet_shouldReturn404() {
        UUID userASetId = UUID.randomUUID();
        when(workoutSetRepository.findByIdAndWorkoutUserId(userASetId, userB)).thenReturn(Optional.empty());

        var principalB = new AuthenticatedUser(userB, "b@barbellic.io", Role.ROLE_USER);

        assertThatThrownBy(() -> controller.toggleSetAnomaly(
            principalB,
            userASetId,
            new ProgressionController.ToggleAnomalyRequest(false)
        ))
            .isInstanceOf(ResponseStatusException.class)
            .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));

        verifyNoInteractions(overrideRepository, progressionAnalyzer, redisTemplate);
    }

    @Test
    @DisplayName("resolveWorkoutExerciseAnomaly: confirmedAnomaly=false clears working sets, saves CONFIRMED_REAL, recomputes, and evicts cache")
    void resolveWorkoutExerciseAnomaly_confirmedReal_updatesWorkingSetsAndEvictsCache() {
        UUID workoutId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        UUID otherExerciseId = UUID.randomUUID();

        Workout workout = new Workout(userA, "w_200", "Push Day", Instant.parse("2026-11-22T10:00:00Z"), null);
        ReflectionTestUtils.setField(workout, "id", workoutId);

        WorkoutSet workingSet1 = new WorkoutSet(
            workout, exerciseId, 0, 0, SetType.NORMAL,
            new BigDecimal("100.00"), 5, null, null, null, new BigDecimal("112.50"), true
        );
        WorkoutSet workingSet2 = new WorkoutSet(
            workout, exerciseId, 0, 1, SetType.NORMAL,
            new BigDecimal("95.00"), 5, null, null, null, new BigDecimal("106.88"), true
        );
        WorkoutSet warmupSet = new WorkoutSet(
            workout, exerciseId, 0, 2, SetType.WARMUP,
            new BigDecimal("40.00"), 8, null, null, null, new BigDecimal("50.00"), true
        );
        WorkoutSet otherExerciseSet = new WorkoutSet(
            workout, otherExerciseId, 1, 0, SetType.NORMAL,
            new BigDecimal("80.00"), 8, null, null, null, new BigDecimal("101.33"), true
        );
        workout.getSets().addAll(List.of(workingSet1, workingSet2, warmupSet, otherExerciseSet));

        ExerciseTemplate template = new ExerciseTemplate(userA, "tpl_bench", "tpl_bench", "Bench Press");
        ReflectionTestUtils.setField(template, "id", exerciseId);

        when(workoutRepository.findById(workoutId)).thenReturn(Optional.of(workout));
        when(templateRepository.findById(exerciseId)).thenReturn(Optional.of(template));
        when(overrideRepository.findById(new WorkoutAnomalyOverrideId(userA, "w_200", "tpl_bench")))
            .thenReturn(Optional.empty());

        dashboardService.resolveWorkoutExerciseAnomaly(userA, workoutId, exerciseId, false);

        assertThat(workingSet1.isAnomaly()).isFalse();
        assertThat(workingSet2.isAnomaly()).isFalse();
        assertThat(warmupSet.isAnomaly()).isTrue();
        assertThat(otherExerciseSet.isAnomaly()).isTrue();
        assertThat(workout.getTotalVolumeKg()).isEqualByComparingTo("975.00");
        verify(workoutRepository).saveAndFlush(workout);

        ArgumentCaptor<WorkoutAnomalyOverride> overrideCaptor = ArgumentCaptor.forClass(WorkoutAnomalyOverride.class);
        verify(overrideRepository).save(overrideCaptor.capture());
        assertThat(overrideCaptor.getValue().getResolution()).isEqualTo(AnomalyResolution.CONFIRMED_REAL);

        verify(progressionAnalyzer).recomputeExercise(userA, exerciseId, "Bench Press", null, false);
        verify(redisTemplate).delete("cache:dashboard:" + userA);
    }

    @Test
    @DisplayName("resolveWorkoutExerciseAnomaly: confirmedAnomaly=true marks working sets and saves CONFIRMED_ANOMALY")
    void resolveWorkoutExerciseAnomaly_confirmedAnomaly_marksWorkingSets() {
        UUID workoutId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();

        Workout workout = new Workout(userA, "w_201", "Pull Day", Instant.parse("2026-11-23T10:00:00Z"), null);
        ReflectionTestUtils.setField(workout, "id", workoutId);
        WorkoutSet workingSet = new WorkoutSet(
            workout, exerciseId, 0, 0, SetType.NORMAL,
            new BigDecimal("180.00"), 5, null, null, null, new BigDecimal("202.50"), false
        );
        workout.getSets().add(workingSet);

        ExerciseTemplate template = new ExerciseTemplate(userA, "tpl_row", "tpl_row", "Cable Row");
        ReflectionTestUtils.setField(template, "id", exerciseId);

        when(workoutRepository.findById(workoutId)).thenReturn(Optional.of(workout));
        when(templateRepository.findById(exerciseId)).thenReturn(Optional.of(template));
        when(overrideRepository.findById(new WorkoutAnomalyOverrideId(userA, "w_201", "tpl_row")))
            .thenReturn(Optional.empty());

        dashboardService.resolveWorkoutExerciseAnomaly(userA, workoutId, exerciseId, true);

        assertThat(workingSet.isAnomaly()).isTrue();
        assertThat(workout.getTotalVolumeKg()).isEqualByComparingTo("0.00");
        ArgumentCaptor<WorkoutAnomalyOverride> overrideCaptor = ArgumentCaptor.forClass(WorkoutAnomalyOverride.class);
        verify(overrideRepository).save(overrideCaptor.capture());
        assertThat(overrideCaptor.getValue().getResolution()).isEqualTo(AnomalyResolution.CONFIRMED_ANOMALY);
        verify(progressionAnalyzer).recomputeExercise(userA, exerciseId, "Cable Row", null, false);
        verify(redisTemplate).delete("cache:dashboard:" + userA);
    }

    @Test
    @DisplayName("resolveWorkoutExerciseAnomaly: cross-tenant workoutId is ignored without mutating data")
    void resolveWorkoutExerciseAnomaly_crossTenantWorkout_isIgnoredSafely() {
        UUID workoutId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();

        Workout userAWorkout = new Workout(userA, "w_202", "Leg Day", Instant.parse("2026-11-24T10:00:00Z"), null);
        ReflectionTestUtils.setField(userAWorkout, "id", workoutId);
        WorkoutSet workingSet = new WorkoutSet(
            userAWorkout, exerciseId, 0, 0, SetType.NORMAL,
            new BigDecimal("140.00"), 5, null, null, null, new BigDecimal("157.50"), true
        );
        userAWorkout.getSets().add(workingSet);

        when(workoutRepository.findById(workoutId)).thenReturn(Optional.of(userAWorkout));

        dashboardService.resolveWorkoutExerciseAnomaly(userB, workoutId, exerciseId, false);

        assertThat(workingSet.isAnomaly()).isTrue();
        verify(workoutRepository, never()).saveAndFlush(any());
        verifyNoInteractions(templateRepository, overrideRepository, progressionAnalyzer, redisTemplate);
    }

    @Test
    @DisplayName("resolveWorkoutExerciseAnomaly: cross-tenant templateId or missing exercise in workout is ignored safely")
    void resolveWorkoutExerciseAnomaly_crossTenantTemplateOrMissingExercise_isIgnoredSafely() {
        UUID workoutId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();

        Workout userAWorkout = new Workout(userA, "w_203", "Push Day", Instant.parse("2026-11-24T10:00:00Z"), null);
        ReflectionTestUtils.setField(userAWorkout, "id", workoutId);
        WorkoutSet workingSet = new WorkoutSet(
            userAWorkout, UUID.randomUUID(), 0, 0, SetType.NORMAL,
            new BigDecimal("100.00"), 5, null, null, null, new BigDecimal("112.50"), false
        );
        userAWorkout.getSets().add(workingSet);

        ExerciseTemplate userBTemplate = new ExerciseTemplate(userB, "tpl_other", "tpl_other", "Bench Press");
        ReflectionTestUtils.setField(userBTemplate, "id", exerciseId);

        when(workoutRepository.findById(workoutId)).thenReturn(Optional.of(userAWorkout));
        when(templateRepository.findById(exerciseId)).thenReturn(Optional.of(userBTemplate));

        dashboardService.resolveWorkoutExerciseAnomaly(userA, workoutId, exerciseId, true);

        ExerciseTemplate userATemplateAbsent = new ExerciseTemplate(userA, "tpl_absent", "tpl_absent", "Absent");
        ReflectionTestUtils.setField(userATemplateAbsent, "id", exerciseId);
        when(templateRepository.findById(exerciseId)).thenReturn(Optional.of(userATemplateAbsent));

        dashboardService.resolveWorkoutExerciseAnomaly(userA, workoutId, exerciseId, true);

        verify(workoutRepository, never()).saveAndFlush(any());
        verifyNoInteractions(overrideRepository, progressionAnalyzer, redisTemplate);
    }

    @Test
    @DisplayName("toggleExerciseUnilateral: recalculates existing working set e1RM, skips warmup, recomputes state, evicts cache, and returns fresh detail")
    void toggleExerciseUnilateral_recalculatesSetsRecomputesStateAndEvictsCache() {
        UUID exerciseId = UUID.randomUUID();
        ExerciseTemplate curls = new ExerciseTemplate(userA, "tpl_curls", "tpl_curls", "Standing Leg Curls");
        ReflectionTestUtils.setField(curls, "id", exerciseId);

        Workout workout = new Workout(userA, "hw_u1", "Lower", Instant.parse("2026-11-22T10:00:00Z"), null);
        WorkoutSet workingSet = new WorkoutSet(
            workout, exerciseId, 0, 0, SetType.NORMAL,
            new BigDecimal("20.00"), 20, null, null, null, null, false
        );
        WorkoutSet warmupSet = new WorkoutSet(
            workout, exerciseId, 0, 1, SetType.WARMUP,
            new BigDecimal("10.00"), 20, null, null, null, new BigDecimal("13.33"), false
        );

        when(templateRepository.findByIdAndUserId(exerciseId, userA)).thenReturn(Optional.of(curls));
        when(workoutSetRepository.findByWorkoutUserIdAndExerciseId(userA, exerciseId))
            .thenReturn(List.of(workingSet, warmupSet));
        when(stateRepository.findById(new ExerciseProgressionStateId(userA, exerciseId)))
            .thenReturn(Optional.of(new ExerciseProgressionState(
                new ExerciseProgressionStateId(userA, exerciseId),
                new BigDecimal("26.67"),
                TrendStatus.INSUFFICIENT,
                new BigDecimal("20.00")
            )));
        when(overrideRepository.findByIdUserIdAndIdExerciseKey(userA, "tpl_curls")).thenReturn(List.of());
        when(workoutSetRepository.findExerciseSessionHistory(userA, exerciseId, 50)).thenReturn(List.of());

        var principal = new AuthenticatedUser(userA, "a@barbellic.io", Role.ROLE_USER);
        var response = controller.toggleExerciseUnilateral(
            principal, exerciseId, 50, new ProgressionController.ToggleUnilateralRequest(true)
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(curls.isUnilateral()).isTrue();
        assertThat(workingSet.getCalculatedE1rm()).isEqualByComparingTo("26.67");
        assertThat(warmupSet.getCalculatedE1rm()).isNull();
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().unilateral()).isTrue();
        verify(workoutSetRepository).saveAll(List.of(workingSet, warmupSet));
        verify(workoutSetRepository).flush();
        verify(progressionAnalyzer).recomputeExercise(userA, exerciseId, "Standing Leg Curls", null, true);
        verify(redisTemplate).delete("cache:dashboard:" + userA);
    }

    @Test
    @DisplayName("toggleExerciseUnilateral: cross-tenant exercise returns 404 Not Found")
    void toggleExerciseUnilateral_otherUsersExercise_returns404() {
        UUID exerciseId = UUID.randomUUID();
        when(templateRepository.findByIdAndUserId(exerciseId, userB)).thenReturn(Optional.empty());

        var principalB = new AuthenticatedUser(userB, "b@barbellic.io", Role.ROLE_USER);
        assertThatThrownBy(() -> controller.toggleExerciseUnilateral(
            principalB, exerciseId, 50, new ProgressionController.ToggleUnilateralRequest(true)
        ))
            .isInstanceOf(ResponseStatusException.class)
            .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));

        verifyNoInteractions(workoutSetRepository, progressionAnalyzer, redisTemplate);
    }
}
