package com.barbellic.progression.internal.service;

import com.barbellic.ingestion.event.SetType;
import com.barbellic.ingestion.event.WorkoutSyncedEvent;
import com.barbellic.progression.event.WorkoutAnalyzedEvent;
import com.barbellic.progression.internal.domain.ExerciseTemplate;
import com.barbellic.progression.internal.domain.Workout;
import com.barbellic.progression.internal.domain.WorkoutSet;
import com.barbellic.progression.internal.domain.math.StrengthMath;
import com.barbellic.progression.internal.repository.ExerciseTemplateRepository;
import com.barbellic.progression.internal.repository.WorkoutRepository;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Service
public class WorkoutIngestionService {

    private final WorkoutRepository workoutRepository;
    private final ExerciseTemplateRepository templateRepository;
    private final PlateauAnalyzer plateauAnalyzer;
    private final ProgressionAnalyzer progressionAnalyzer;
    private final StringRedisTemplate redisTemplate;

    public WorkoutIngestionService(
        WorkoutRepository workoutRepository,
        ExerciseTemplateRepository templateRepository,
        PlateauAnalyzer plateauAnalyzer,
        ProgressionAnalyzer progressionAnalyzer,
        StringRedisTemplate redisTemplate
    ) {
        this.workoutRepository = workoutRepository;
        this.templateRepository = templateRepository;
        this.plateauAnalyzer = plateauAnalyzer;
        this.progressionAnalyzer = progressionAnalyzer;
        this.redisTemplate = redisTemplate;
    }

    @Transactional
    public void upsert(WorkoutSyncedEvent event) {
        Workout workout = workoutRepository
            .findByUserIdAndHevyWorkoutId(event.userId(), event.hevyWorkoutId())
            .orElseGet(() -> new Workout(
                event.userId(),
                event.hevyWorkoutId(),
                event.title(),
                event.startTime(),
                event.endTime()
            ));
        workout.applyMetadata(event.title(), event.description(), event.startTime(), event.endTime());

        //remove old
        workout.getSets().clear();
        workoutRepository.saveAndFlush(workout);

        //resolve templates
        Map<String, ExerciseTemplate> resolvedTemplates = new HashMap<>();
        Map<UUID, ExerciseTemplate> templatesById = new LinkedHashMap<>();
        Map<UUID, List<WorkoutSet>> setsByExercise = new LinkedHashMap<>();

        //insert new sets and group by exerciseId
        for (var s : event.sets()) {
            ExerciseTemplate template = resolveTemplate(
                event.userId(),
                s.exerciseTemplateId(),
                s.exerciseTitle(),
                s.muscleGroup(),
                s.equipmentCategory(),
                resolvedTemplates
            );
            templatesById.putIfAbsent(template.getId(), template);

            BigDecimal calculatedE1rm = computeE1rm(s.setType(), s.weightKg(), s.reps(), template.isUnilateral());

            WorkoutSet workoutSet = new WorkoutSet(
                workout,
                template.getId(),
                s.exerciseIndex(),
                s.setIndex(),
                s.setType(),
                toBigDecimal(s.weightKg()),
                s.reps(),
                toBigDecimal(s.rpe()),
                s.durationSeconds(),
                toBigDecimal(s.distanceMeters()),
                calculatedE1rm,
                false,
                s.exerciseNotes(),
                s.supersetId(),
                s.restSeconds()
            );

            workout.getSets().add(workoutSet);
            setsByExercise.computeIfAbsent(template.getId(), _ -> new ArrayList<>()).add(workoutSet);
        }

        //run statistical outlier check once per exercise using the session's top working set
        List<WorkoutAnalyzedEvent.AnomalyFlag> anomalies = new ArrayList<>();
        Map<UUID, Double> currentNonAnomalousBestByExercise = new HashMap<>();

        for (var entry : setsByExercise.entrySet()) {
            UUID exerciseId = entry.getKey();
            List<WorkoutSet> exerciseSets = entry.getValue();
            ExerciseTemplate template = templatesById.get(exerciseId);

            OptionalDouble sessionTopE1rm = exerciseSets.stream()
                .filter(ws -> ws.getSetType() == SetType.NORMAL || ws.getSetType() == SetType.FAILURE)
                .map(WorkoutSet::getCalculatedE1rm)
                .filter(Objects::nonNull)
                .mapToDouble(BigDecimal::doubleValue)
                .max();

            if (sessionTopE1rm.isPresent()) {
                var assessment = plateauAnalyzer.assessSession(
                    event.userId(),
                    exerciseId,
                    event.hevyWorkoutId(),
                    template.getExerciseKey(),
                    event.startTime(),
                    sessionTopE1rm.getAsDouble()
                );

                if (assessment.isPresent()) {
                    for (WorkoutSet ws : exerciseSets) {
                        if (ws.getSetType() != SetType.WARMUP) {
                            ws.setAnomaly(true);
                        }
                    }
                    if (!assessment.get().userConfirmed()) {
                        // Add ONE AnomalyFlag per newly detected exercise outlier
                        anomalies.add(new WorkoutAnalyzedEvent.AnomalyFlag(
                            exerciseId,
                            exerciseSets.getFirst().getExerciseIndex(),
                            template.getTitle(),
                            sessionTopE1rm.getAsDouble(),
                            assessment.get().baselineMedianE1rm(),
                            assessment.get().deviationPct()
                        ));
                    }
                }

            }

            exerciseSets.stream()
                .filter(ws -> !ws.isAnomaly() && ws.getSetType() != SetType.WARMUP && ws.getCalculatedE1rm() != null)
                .map(WorkoutSet::getCalculatedE1rm)
                .mapToDouble(BigDecimal::doubleValue)
                .max()
                .ifPresent(best -> currentNonAnomalousBestByExercise.put(exerciseId, best));
        }

        // 4) Recompute clean working volume excluding anomalous sets, flush for native SQL, then recompute & publish
        workout.recalculateCleanVolumeKg();
        workoutRepository.saveAndFlush(workout);

        if (event.shouldAutoGenerateReview()) {
            progressionAnalyzer.recomputeAndPublish(
                workout,
                templatesById,
                currentNonAnomalousBestByExercise,
                anomalies
            );
        } else {
            progressionAnalyzer.recomputeAndPublish(
                workout,
                templatesById,
                currentNonAnomalousBestByExercise,
                anomalies,
                false
            );
        }

        // 5) Evict dashboard cache ONLY after PostgreSQL commits
        UUID userId = event.userId();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    redisTemplate.delete("cache:dashboard:" + userId);
                }
            });
        } else {
            redisTemplate.delete("cache:dashboard:" + userId);
        }
    }

    private ExerciseTemplate resolveTemplate(
        UUID userId,
        String hevyTemplateId,
        String title,
        String muscleGroup,
        String equipmentCategory,
        Map<String, ExerciseTemplate> cache
    ) {
        String key = (hevyTemplateId != null && !hevyTemplateId.isBlank())
            ? hevyTemplateId
            : "title:" + title.trim().toLowerCase(Locale.ROOT);

        return cache.computeIfAbsent(key, k ->
            templateRepository.findByUserIdAndExerciseKey(userId, k)
                .map(existing -> {
                    boolean dirty = false;
                    if (hevyTemplateId != null && !existing.getTitle().equals(title)) {
                        existing.setTitle(title);
                        dirty = true;
                    }
                    if (muscleGroup != null && !muscleGroup.equals(existing.getMuscleGroup())) {
                        existing.setMuscleGroup(muscleGroup);
                        dirty = true;
                    }
                    if (equipmentCategory != null && !equipmentCategory.equals(existing.getEquipmentCategory())) {
                        existing.setEquipmentCategory(equipmentCategory);
                        dirty = true;
                    }
                    return dirty ? templateRepository.save(existing) : existing;
                })
                .orElseGet(() -> {
                    ExerciseTemplate created = new ExerciseTemplate(userId, k, hevyTemplateId, title);
                    created.setMuscleGroup(muscleGroup);
                    created.setEquipmentCategory(equipmentCategory);
                    return templateRepository.save(created);
                })
        );
    }

    private static BigDecimal toBigDecimal(Double value) {
        return value != null ? BigDecimal.valueOf(value) : null;
    }

    private static BigDecimal computeE1rm(SetType setType, Double weightKg, Integer reps, boolean unilateral) {
        if (setType == SetType.WARMUP || weightKg == null || reps == null) {
            return null;
        }
        OptionalDouble result = StrengthMath.brzyckiE1rm(weightKg, reps, unilateral);
        if (result.isEmpty()) {
            return null;
        }
        return BigDecimal.valueOf(result.getAsDouble()).setScale(2, RoundingMode.HALF_UP);
    }
}
