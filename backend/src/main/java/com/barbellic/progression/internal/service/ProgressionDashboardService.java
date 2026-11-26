package com.barbellic.progression.internal.service;

import com.barbellic.ingestion.event.SetType;
import com.barbellic.progression.internal.domain.*;
import com.barbellic.progression.internal.dto.DashboardResponse;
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

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ProgressionDashboardService {
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);
    private static final int MAX_PAGE_SIZE = 50;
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
        List<Workout> recentWorkouts = workoutRepository
            .findByUserIdAndStartedAtGreaterThanEqualOrderByStartedAtDesc(userId, thirtyDaysAgo);

        double totalVolume30d = recentWorkouts.stream()
            .mapToDouble(w -> w.getTotalVolumeKg().doubleValue())
            .sum();

        List<ExerciseProgressionState> states = stateRepository.findByIdUserId(userId);
        List<UUID> exerciseIds = states.stream().map(s -> s.getId().getExerciseId()).toList();
        Map<UUID, ExerciseTemplate> templatesById = templateRepository.findAllById(exerciseIds).stream()
            .collect(Collectors.toMap(ExerciseTemplate::getId, Function.identity()));

        List<DashboardResponse.ExerciseProgressionSummary> tracked = states.stream()
            .map(s -> {
                ExerciseTemplate tpl = templatesById.get(s.getId().getExerciseId());
                return new DashboardResponse.ExerciseProgressionSummary(
                    s.getId().getExerciseId(),
                    tpl != null ? tpl.getTitle() : "Unknown Exercise",
                    s.getBestE1rmKg() != null ? s.getBestE1rmKg().doubleValue() : null,
                    s.getTrendStatus(),
                    (s.getSuggestedNextWeightKg() != null) ? s.getSuggestedNextWeightKg().doubleValue() : null,
                    s.getUpdatedAt()
                );
            })
            .toList();

        List<DashboardResponse.RecentWorkoutSummary> summaries = recentWorkouts.stream()
            .map(w -> new DashboardResponse.RecentWorkoutSummary(
                w.getId(),
                w.getTitle(),
                w.getStartedAt(),
                w.getTotalVolumeKg().doubleValue(),
                w.getSets().size(),
                w.getSets().stream().anyMatch(WorkoutSet::isAnomaly)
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

            exercises.add(new WorkoutDetailResponse.WorkoutExerciseDetail(
                key.exerciseId(),
                exerciseTitle,
                key.exerciseIndex(),
                blockHasAnomalies,
                overrideResolution,
                setDetails
            ));
        }

        return new WorkoutDetailResponse(
            workout.getId(),
            workout.getHevyWorkoutId(),
            workout.getTitle(),
            workout.getStartedAt(),
            workout.getEndedAt(),
            workout.getTotalVolumeKg().doubleValue(),
            workoutHasAnomalies,
            exercises
        );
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

        progressionAnalyzer.recomputeExercise(userId, exerciseId, template.getTitle(), null);
        evictDashboardCacheAfterCommit(userId);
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
