package com.barbellic.progression.internal.service;

import com.barbellic.ingestion.event.SetType;
import com.barbellic.progression.event.TrendStatus;
import com.barbellic.progression.internal.domain.*;
import com.barbellic.progression.internal.domain.math.StrengthMath;
import com.barbellic.progression.internal.dto.DashboardResponse;
import com.barbellic.progression.internal.dto.ExerciseDetailResponse;
import com.barbellic.progression.internal.dto.WeeklyVolumePoint;
import com.barbellic.progression.internal.dto.WorkoutDetailResponse;
import com.barbellic.progression.internal.dto.WorkoutListPageResponse;
import com.barbellic.progression.internal.repository.*;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ProgressionDashboardService {
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);
    private static final int MAX_PAGE_SIZE = 50;
    private static final int MAX_EXERCISE_HISTORY_LIMIT = 200;
    private static final int MAX_WEEKLY_VOLUME_WEEKS = 52;
    private static final Logger log = LoggerFactory.getLogger(ProgressionDashboardService.class);

    private record ExerciseBlockKey(int exerciseIndex, UUID exerciseId) {}


    private final WorkoutRepository workoutRepository;
    private final WorkoutSetRepository workoutSetRepository;
    private final ExerciseTemplateRepository templateRepository;
    private final ExerciseProgressionStateRepository stateRepository;
    private final WorkoutAnomalyOverrideRepository overrideRepository;
    private final ProgressionAnalyzer progressionAnalyzer;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public ProgressionDashboardService(
        WorkoutRepository workoutRepository,
        WorkoutSetRepository workoutSetRepository,
        ExerciseTemplateRepository templateRepository,
        ExerciseProgressionStateRepository stateRepository,
        WorkoutAnomalyOverrideRepository overrideRepository,
        ProgressionAnalyzer progressionAnalyzer,
        StringRedisTemplate redisTemplate,
        ObjectMapper objectMapper
    ) {
        this.workoutRepository = workoutRepository;
        this.workoutSetRepository = workoutSetRepository;
        this.templateRepository = templateRepository;
        this.stateRepository = stateRepository;
        this.overrideRepository = overrideRepository;
        this.progressionAnalyzer = progressionAnalyzer;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public DashboardResponse getDashboard(UUID userId) {
        String cacheKey = "cache:dashboard:" + userId;
        String cachedJson = redisTemplate.opsForValue().get(cacheKey);
        if (cachedJson != null) {
            return objectMapper.readValue(cachedJson, DashboardResponse.class);
        }

        Instant thirtyDaysAgo = Instant.now().minus(30, ChronoUnit.DAYS);
        List<WorkoutRepository.WorkoutSummaryProjection> recentWorkouts = workoutRepository
            .findRecentWorkoutSummariesSince(userId, thirtyDaysAgo);

        double totalVolume30d = recentWorkouts.stream()
            .mapToDouble(w -> w.getTotalVolumeKg().doubleValue())
            .sum();

        Instant now = Instant.now();
        List<ExerciseProgressionState> states = stateRepository.findByIdUserId(userId);
        List<UUID> exerciseIds = states.stream().map(s -> s.getId().getExerciseId()).toList();
        Map<UUID, ExerciseTemplate> templatesById = templateRepository.findAllById(exerciseIds).stream()
            .collect(Collectors.toMap(ExerciseTemplate::getId, Function.identity()));
        Map<UUID, WorkoutSetRepository.LatestExerciseTopSetProjection> latestTopSetsByExerciseId = exerciseIds.isEmpty()
            ? Map.of()
            : workoutSetRepository.findLatestNonAnomalousTopSetsByUserId(userId).stream()
                .collect(Collectors.toMap(
                    WorkoutSetRepository.LatestExerciseTopSetProjection::getExerciseId,
                    Function.identity(),
                    (a, _) -> a
                ));
        Map<UUID, WorkoutSetRepository.ExerciseActivityProjection> activityByExerciseId = exerciseIds.isEmpty()
            ? Map.of()
            : workoutSetRepository.findExerciseActivityStatsByUserId(userId, now.minus(60, ChronoUnit.DAYS)).stream()
                .collect(Collectors.toMap(
                    WorkoutSetRepository.ExerciseActivityProjection::getExerciseId,
                    Function.identity(),
                    (a, _) -> a
                ));

        List<DashboardResponse.ExerciseProgressionSummary> tracked = states.stream()
            .map(s -> {
                UUID exerciseId = s.getId().getExerciseId();
                ExerciseTemplate tpl = templatesById.get(exerciseId);
                boolean unilateral = tpl != null && tpl.isUnilateral();
                WorkoutSetRepository.LatestExerciseTopSetProjection topSet = latestTopSetsByExerciseId.get(exerciseId);
                Double topWeight = topSet != null && topSet.getTopWeightKg() != null ? topSet.getTopWeightKg().doubleValue() : null;
                Integer topReps = topSet != null ? topSet.getTopReps() : null;
                return new DashboardResponse.ExerciseProgressionSummary(
                    exerciseId,
                    tpl != null ? tpl.getTitle() : "Unknown Exercise",
                    s.getBestE1rmKg() != null ? s.getBestE1rmKg().doubleValue() : null,
                    s.getTrendStatus(),
                    resolveEffectiveNextWeight(s, topWeight, topReps, unilateral),
                    topWeight,
                    topReps,
                    unilateral,
                    s.getUpdatedAt()
                );
            })
            .sorted(
                Comparator.comparing(
                        (DashboardResponse.ExerciseProgressionSummary s) ->
                            s.lastTopWeightKg() == null && s.bestE1rmKg() == null
                    )
                    .thenComparing(
                        Comparator.comparingDouble((DashboardResponse.ExerciseProgressionSummary s) ->
                            relevanceScore(s, activityByExerciseId.get(s.exerciseId()), now)
                        ).reversed()
                    )
                    .thenComparing(
                        DashboardResponse.ExerciseProgressionSummary::updatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())
                    )
                    .thenComparing(
                        DashboardResponse.ExerciseProgressionSummary::exerciseTitle,
                        String.CASE_INSENSITIVE_ORDER
                    )
            )
            .toList();

        List<DashboardResponse.RecentWorkoutSummary> summaries = recentWorkouts.stream()
            .map(w -> new DashboardResponse.RecentWorkoutSummary(
                w.getWorkoutId(),
                w.getTitle(),
                w.getStartedAt(),
                w.getTotalVolumeKg().doubleValue(),
                w.getTotalSets(),
                w.isHasAnomalies()
            ))
            .toList();

        DashboardResponse response = new DashboardResponse(
            totalVolume30d,
            recentWorkouts.size(),
            progressionAnalyzer.computeAcwr(userId),
            tracked,
            summaries
        );

        redisTemplate.opsForValue().set(cacheKey, objectMapper.writeValueAsString(response), CACHE_TTL);
        return response;
    }

    @Transactional(readOnly = true)
    public WorkoutListPageResponse listWorkouts(UUID userId, int page, int size, @Nullable Boolean hasAnomalies) {
        int clampedPage = Math.max(0, page);
        int clampedSize = Math.clamp(size, 1, MAX_PAGE_SIZE);
        PageRequest pageable = PageRequest.of(clampedPage, clampedSize);

        Page<WorkoutRepository.WorkoutSummaryProjection> results = hasAnomalies == null
            ? workoutRepository.findWorkoutSummaries(userId, pageable)
            : workoutRepository.findWorkoutSummariesByAnomalyState(userId, hasAnomalies, pageable);

        List<WorkoutListPageResponse.WorkoutSummaryItem> items = results.getContent().stream()
            .map(row -> new WorkoutListPageResponse.WorkoutSummaryItem(
                row.getWorkoutId(),
                row.getTitle(),
                row.getStartedAt(),
                row.getEndedAt(),
                row.getTotalVolumeKg().doubleValue(),
                row.getTotalSets(),
                row.getExerciseCount(),
                row.isHasAnomalies()
            ))
            .toList();

        return new WorkoutListPageResponse(
            items,
            results.getNumber(),
            results.getSize(),
            results.getTotalElements(),
            results.getTotalPages(),
            results.hasNext()
        );
    }

    @Transactional(readOnly = true)
    public WorkoutDetailResponse getWorkoutDetail(UUID userId, UUID workoutId) {
        Workout workout = workoutRepository.findDetailedByIdAndUserId(workoutId, userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Workout not found"));

        List<WorkoutSet> orderedSets = workout.getSets().stream()
            .sorted(Comparator.comparingInt(WorkoutSet::getExerciseIndex).thenComparingInt(WorkoutSet::getSetIndex))
            .toList();

        List<UUID> distinctExerciseIds = orderedSets.stream()
            .map(WorkoutSet::getExerciseId)
            .distinct()
            .toList();

        Map<UUID, ExerciseTemplate> templatesById = distinctExerciseIds.isEmpty()
            ? Map.of()
            : templateRepository.findAllById(distinctExerciseIds).stream()
                .collect(Collectors.toMap(ExerciseTemplate::getId, Function.identity()));

        List<ExerciseProgressionStateId> stateIds = distinctExerciseIds.stream()
            .map(exId -> new ExerciseProgressionStateId(userId, exId))
            .toList();
        Map<UUID, ExerciseProgressionState> statesByExerciseId = stateIds.isEmpty()
            ? Map.of()
            : stateRepository.findAllById(stateIds).stream()
                .collect(Collectors.toMap(s -> s.getId().getExerciseId(), Function.identity(), (a, _) -> a));

        Map<UUID, WorkoutSetRepository.LatestExerciseTopSetProjection> latestTopSetsByExerciseId = distinctExerciseIds.isEmpty()
            ? Map.of()
            : workoutSetRepository.findLatestNonAnomalousTopSetsByUserId(userId).stream()
                .collect(Collectors.toMap(
                    WorkoutSetRepository.LatestExerciseTopSetProjection::getExerciseId,
                    Function.identity(),
                    (a, _) -> a
                ));

        Map<String, AnomalyResolution> overridesByKey = overrideRepository
            .findByIdUserIdAndIdHevyWorkoutId(userId, workout.getHevyWorkoutId())
            .stream()
            .collect(Collectors.toMap(
                o -> o.getId().getExerciseKey(),
                WorkoutAnomalyOverride::getResolution,
                (a, _) -> a
            ));

        Map<ExerciseBlockKey, List<WorkoutSet>> grouped = new LinkedHashMap<>();
        for (WorkoutSet set : orderedSets) {
            grouped.computeIfAbsent(
                new ExerciseBlockKey(set.getExerciseIndex(), set.getExerciseId()),
                _ -> new ArrayList<>()
            ).add(set);
        }

        List<WorkoutDetailResponse.WorkoutExerciseDetail> exercises = new ArrayList<>(grouped.size());
        boolean workoutHasAnomalies = false;

        for (var entry : grouped.entrySet()) {
            ExerciseBlockKey key = entry.getKey();
            List<WorkoutSet> sets = entry.getValue();
            ExerciseTemplate template = templatesById.get(key.exerciseId());
            String exerciseTitle = template != null ? template.getTitle() : "Unknown Exercise";
            AnomalyResolution overrideResolution = template != null
                ? overridesByKey.get(template.getExerciseKey())
                : null;

            boolean blockHasAnomalies = sets.stream().anyMatch(WorkoutSet::isAnomaly);
            if (blockHasAnomalies) {
                workoutHasAnomalies = true;
            }

            List<WorkoutDetailResponse.WorkoutSetDetail> setDetails = sets.stream()
                .map(s -> new WorkoutDetailResponse.WorkoutSetDetail(
                    s.getId(),
                    s.getExerciseId(),
                    exerciseTitle,
                    s.getExerciseIndex(),
                    s.getSetIndex(),
                    s.getSetType(),
                    s.getWeightKg() != null ? s.getWeightKg().doubleValue() : null,
                    s.getReps(),
                    s.getRpe() != null ? s.getRpe().doubleValue() : null,
                    s.getDurationSec(),
                    s.getDistanceMeters() != null ? s.getDistanceMeters().doubleValue() : null,
                    s.getCalculatedE1rm() != null ? s.getCalculatedE1rm().doubleValue() : null,
                    s.isAnomaly()
                ))
                .toList();

            WorkoutSet firstSet = sets.getFirst();
            ExerciseProgressionState exState = statesByExerciseId.get(key.exerciseId());
            WorkoutSetRepository.LatestExerciseTopSetProjection topSet = latestTopSetsByExerciseId.get(key.exerciseId());
            Double topW = topSet != null && topSet.getTopWeightKg() != null ? topSet.getTopWeightKg().doubleValue() : null;
            Integer topR = topSet != null ? topSet.getTopReps() : null;
            boolean unilateral = template != null && template.isUnilateral();
            exercises.add(new WorkoutDetailResponse.WorkoutExerciseDetail(
                key.exerciseId(),
                exerciseTitle,
                key.exerciseIndex(),
                template != null ? template.getMuscleGroup() : null,
                template != null ? template.getEquipmentCategory() : null,
                firstSet.getExerciseNotes(),
                firstSet.getSupersetId(),
                firstSet.getRestSeconds(),
                blockHasAnomalies,
                overrideResolution,
                resolveEffectiveNextWeight(exState, topW, topR, unilateral),
                exState != null ? exState.getTrendStatus() : null,
                unilateral,
                setDetails
            ));
        }

        return new WorkoutDetailResponse(
            workout.getId(),
            workout.getHevyWorkoutId(),
            workout.getTitle(),
            workout.getDescription(),
            workout.getStartedAt(),
            workout.getEndedAt(),
            workout.getTotalVolumeKg().doubleValue(),
            workoutHasAnomalies,
            exercises
        );
    }

    @Transactional(readOnly = true)
    public ExerciseDetailResponse getExerciseDetail(UUID userId, UUID exerciseId, int limit) {
        ExerciseTemplate template = templateRepository.findByIdAndUserId(exerciseId, userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Exercise not found"));

        int clampedLimit = Math.clamp(limit, 1, MAX_EXERCISE_HISTORY_LIMIT);

        ExerciseProgressionState state = stateRepository
            .findById(new ExerciseProgressionStateId(userId, exerciseId))
            .orElse(null);

        Map<String, AnomalyResolution> overridesByHevyWorkoutId = overrideRepository
            .findByIdUserIdAndIdExerciseKey(userId, template.getExerciseKey())
            .stream()
            .collect(Collectors.toMap(
                o -> o.getId().getHevyWorkoutId(),
                WorkoutAnomalyOverride::getResolution,
                (a, _) -> a
            ));

        List<WorkoutSetRepository.ExerciseSessionHistoryProjection> rowsNewestFirst =
            workoutSetRepository.findExerciseSessionHistory(userId, exerciseId, clampedLimit);

        List<ExerciseDetailResponse.ExerciseSessionPoint> pointsNewestFirst = rowsNewestFirst.stream()
            .map(row -> new ExerciseDetailResponse.ExerciseSessionPoint(
                row.getWorkoutId(),
                row.getWorkoutTitle(),
                row.getStartedAt(),
                row.getBestE1rmKg() != null ? row.getBestE1rmKg().doubleValue() : null,
                row.getTopWeightKg() != null ? row.getTopWeightKg().doubleValue() : null,
                row.getTopReps(),
                row.getExerciseVolumeKg().doubleValue(),
                row.isAnomalous(),
                overridesByHevyWorkoutId.get(row.getHevyWorkoutId())
            ))
            .toList();

        List<ExerciseDetailResponse.ExerciseSessionPoint> flaggedSessions = pointsNewestFirst.stream()
            .filter(ExerciseDetailResponse.ExerciseSessionPoint::anomalous)
            .toList();

        List<ExerciseDetailResponse.ExerciseSessionPoint> sessionsOldestFirst = new ArrayList<>(pointsNewestFirst);
        Collections.reverse(sessionsOldestFirst);

        ExerciseDetailResponse.ExerciseSessionPoint latestCleanPoint = pointsNewestFirst.stream()
            .filter(p -> !p.anomalous() && p.topWeightKg() != null && p.topReps() != null)
            .findFirst()
            .orElse(null);

        boolean unilateral = template.isUnilateral();
        return new ExerciseDetailResponse(
            exerciseId,
            template.getTitle(),
            unilateral,
            state != null && state.getBestE1rmKg() != null ? state.getBestE1rmKg().doubleValue() : null,
            state != null ? state.getTrendStatus() : TrendStatus.INSUFFICIENT,
            resolveEffectiveNextWeight(
                state,
                latestCleanPoint != null ? latestCleanPoint.topWeightKg() : null,
                latestCleanPoint != null ? latestCleanPoint.topReps() : null,
                unilateral
            ),
            state != null ? state.getUpdatedAt() : null,
            sessionsOldestFirst,
            flaggedSessions
        );
    }

    private static @Nullable Double resolveEffectiveNextWeight(
        @Nullable ExerciseProgressionState state,
        @Nullable Double topWeightKg,
        @Nullable Integer topReps,
        boolean unilateral
    ) {
        Double stored = (state != null && state.getSuggestedNextWeightKg() != null)
            ? state.getSuggestedNextWeightKg().doubleValue()
            : null;
        TrendStatus trend = state != null ? state.getTrendStatus() : TrendStatus.INSUFFICIENT;
        if (topWeightKg != null && topWeightKg > 0 && topReps != null && topReps > 0) {
            if (stored == null || (trend == TrendStatus.PLATEAU && stored < topWeightKg)) {
                return StrengthMath.suggestNextWeight(
                    topWeightKg,
                    StrengthMath.effectiveReps(topReps, unilateral),
                    null,
                    trend,
                    new StrengthMath.RepRange(6, 12),
                    2.5
                );
            }
        }
        return stored;
    }

    private static double relevanceScore(
        DashboardResponse.ExerciseProgressionSummary summary,
        WorkoutSetRepository.@Nullable ExerciseActivityProjection activity,
        Instant now
    ) {
        int recent = activity != null ? activity.getRecentSessions() : 0;
        int total = activity != null ? activity.getTotalSessions() : 0;
        Instant lastAt = (activity != null && activity.getLastPerformedAt() != null)
            ? activity.getLastPerformedAt()
            : summary.updatedAt();
        double recencyBoost = 0.0;
        if (lastAt != null) {
            long daysAgo = Math.max(0L, ChronoUnit.DAYS.between(lastAt, now));
            recencyBoost = Math.max(0.0, 8.0 * (1.0 - daysAgo / 90.0));
        }
        double trendBoost = summary.trend() != TrendStatus.INSUFFICIENT ? 10.0 : 0.0;
        return (recent * 5.0) + (Math.min(total, 30) * 1.5) + trendBoost + recencyBoost;
    }

    @Transactional(readOnly = true)
    public List<WeeklyVolumePoint> getWeeklyVolume(UUID userId, int weeks) {
        int clampedWeeks = Math.clamp(weeks, 1, MAX_WEEKLY_VOLUME_WEEKS);
        LocalDate currentWeekMonday = LocalDate.now(ZoneOffset.UTC)
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate startWeekMonday = currentWeekMonday.minusWeeks(clampedWeeks - 1L);
        Instant since = startWeekMonday.atStartOfDay(ZoneOffset.UTC).toInstant();

        Map<LocalDate, WorkoutRepository.WeeklyVolumeProjection> byWeek = workoutRepository
            .findWeeklyVolumeSince(userId, since)
            .stream()
            .collect(Collectors.toMap(
                WorkoutRepository.WeeklyVolumeProjection::getWeekStart,
                Function.identity(),
                (a, _) -> a
            ));

        List<WeeklyVolumePoint> series = new ArrayList<>(clampedWeeks);
        for (int i = 0; i < clampedWeeks; i++) {
            LocalDate weekStart = startWeekMonday.plusWeeks(i);
            var row = byWeek.get(weekStart);
            series.add(new WeeklyVolumePoint(
                weekStart,
                row != null ? row.getTotalVolumeKg().doubleValue() : 0.0,
                row != null ? row.getWorkoutCount() : 0
            ));
        }
        return series;
    }

    @Transactional
    public void toggleWorkoutExerciseAnomaly(UUID userId, UUID workoutId, UUID exerciseId, boolean anomaly) {
        Workout workout = workoutRepository.findDetailedByIdAndUserId(workoutId, userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Workout not found"));

        ExerciseTemplate template = templateRepository.findByIdAndUserId(exerciseId, userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Exercise template not found"));

        boolean hasMatchingSet = workout.getSets().stream()
            .anyMatch(s -> s.getExerciseId().equals(exerciseId));
        if (!hasMatchingSet) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Exercise not found in workout");
        }

        applyExerciseAnomaly(workout, userId, template, anomaly);
    }

    @Transactional
    public void toggleSetAnomaly(UUID userId, UUID setID, boolean anomaly) {
        WorkoutSet set = workoutSetRepository.findByIdAndWorkoutUserId(setID, userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Workout set not found"));

        ExerciseTemplate template = templateRepository.findById(set.getExerciseId())
            .filter(t -> userId.equals(t.getUserId()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Exercise template not found"));

        applyExerciseAnomaly(set.getWorkout(), userId, template, anomaly);
    }

    @Transactional
    public void resolveWorkoutExerciseAnomaly(
        UUID userId,
        UUID workoutId,
        UUID exerciseId,
        boolean confirmedAnomaly
    ) {
        Workout workout = workoutRepository.findById(workoutId).orElse(null);
        if (workout == null || !userId.equals(workout.getUserId())) {
            log.warn(
                "Ignoring anomaly feedback for missing or unauthorized workoutId={} userId={}",
                workoutId, userId
            );
            return;
        }
        ExerciseTemplate template = templateRepository.findById(exerciseId).orElse(null);
        if (template == null || !userId.equals(template.getUserId())) {
            log.warn(
                "Ignoring anomaly feedback for missing or unauthorized exerciseId={} userId={}",
                exerciseId, userId
            );
            return;
        }
        boolean hasMatchingSet = workout.getSets().stream()
            .anyMatch(s -> s.getExerciseId().equals(exerciseId));
        if (!hasMatchingSet) {
            log.warn(
                "Ignoring anomaly feedback for exerciseId={} absent from workoutId={} userId={}",
                exerciseId, workoutId, userId
            );
            return;
        }
        applyExerciseAnomaly(workout, userId, template, confirmedAnomaly);
    }

    private void applyExerciseAnomaly(
        Workout workout,
        UUID userId,
        ExerciseTemplate template,
        boolean confirmedAnomaly
    ) {
        UUID exerciseId = template.getId();
        for (WorkoutSet set : workout.getSets()) {
            if (set.getExerciseId().equals(exerciseId) && set.getSetType() != SetType.WARMUP) {
                set.setAnomaly(confirmedAnomaly);
            }
        }
        workout.recalculateCleanVolumeKg();
        workoutRepository.saveAndFlush(workout);

        var overrideId = new WorkoutAnomalyOverrideId(
            userId,
            workout.getHevyWorkoutId(),
            template.getExerciseKey()
        );
        AnomalyResolution resolution = confirmedAnomaly
            ? AnomalyResolution.CONFIRMED_ANOMALY
            : AnomalyResolution.CONFIRMED_REAL;

        WorkoutAnomalyOverride anomalyOverride = overrideRepository.findById(overrideId)
            .orElseGet(() -> new WorkoutAnomalyOverride(overrideId, resolution));
        anomalyOverride.setResolution(resolution);
        overrideRepository.save(anomalyOverride);

        progressionAnalyzer.recomputeExercise(userId, exerciseId, template.getTitle(), null, template.isUnilateral());
        evictDashboardCacheAfterCommit(userId);
    }

    @Transactional
    public ExerciseDetailResponse toggleExerciseUnilateral(UUID userId, UUID exerciseId, boolean unilateral, int limit) {
        ExerciseTemplate template = templateRepository.findByIdAndUserId(exerciseId, userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Exercise not found"));

        if (template.isUnilateral() != unilateral) {
            template.setUnilateral(unilateral);
            templateRepository.save(template);

            List<WorkoutSet> sets = workoutSetRepository.findByWorkoutUserIdAndExerciseId(userId, exerciseId);
            for (WorkoutSet set : sets) {
                if (set.getSetType() == SetType.WARMUP || set.getWeightKg() == null || set.getReps() == null) {
                    set.setCalculatedE1rm(null);
                    continue;
                }
                OptionalDouble result = StrengthMath.brzyckiE1rm(
                    set.getWeightKg().doubleValue(),
                    set.getReps(),
                    unilateral
                );
                set.setCalculatedE1rm(
                    result.isPresent()
                        ? BigDecimal.valueOf(result.getAsDouble()).setScale(2, RoundingMode.HALF_UP)
                        : null
                );
            }
            workoutSetRepository.saveAll(sets);
            workoutSetRepository.flush();

            progressionAnalyzer.recomputeExercise(userId, exerciseId, template.getTitle(), null, unilateral);
            evictDashboardCacheAfterCommit(userId);
        }

        return getExerciseDetail(userId, exerciseId, limit);
    }

    private void evictDashboardCacheAfterCommit(UUID userId) {
        String key = "cache:dashboard:" + userId;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    redisTemplate.delete(key);
                }
            });
        } else {
            redisTemplate.delete(key);
        }
    }
}
