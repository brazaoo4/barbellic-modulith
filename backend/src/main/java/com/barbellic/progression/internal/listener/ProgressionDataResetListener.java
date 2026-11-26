package com.barbellic.progression.internal.listener;

import com.barbellic.progression.internal.repository.BodyMeasurementRepository;
import com.barbellic.progression.internal.repository.ExerciseProgressionStateRepository;
import com.barbellic.progression.internal.repository.ExerciseTemplateRepository;
import com.barbellic.progression.internal.repository.WorkoutAnomalyOverrideRepository;
import com.barbellic.progression.internal.repository.WorkoutRepository;
import com.barbellic.shared.event.UserTrainingDataClearedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ProgressionDataResetListener {

    private final WorkoutAnomalyOverrideRepository overrideRepository;
    private final ExerciseProgressionStateRepository stateRepository;
    private final WorkoutRepository workoutRepository;
    private final ExerciseTemplateRepository templateRepository;
    private final BodyMeasurementRepository bodyMeasurementRepository;
    private final StringRedisTemplate redisTemplate;

    public ProgressionDataResetListener(
        WorkoutAnomalyOverrideRepository overrideRepository,
        ExerciseProgressionStateRepository stateRepository,
        WorkoutRepository workoutRepository,
        ExerciseTemplateRepository templateRepository,
        BodyMeasurementRepository bodyMeasurementRepository,
        StringRedisTemplate redisTemplate
    ) {
        this.overrideRepository = overrideRepository;
        this.stateRepository = stateRepository;
        this.workoutRepository = workoutRepository;
        this.templateRepository = templateRepository;
        this.bodyMeasurementRepository = bodyMeasurementRepository;
        this.redisTemplate = redisTemplate;
    }

    @EventListener
    @Transactional
    public void onUserTrainingDataCleared(UserTrainingDataClearedEvent event) {
        var userId = event.userId();
        overrideRepository.deleteByUserId(userId);
        stateRepository.deleteByUserId(userId);
        workoutRepository.deleteByUserId(userId);
        templateRepository.deleteByUserId(userId);
        if (event.includePersonalLogs()) {
            bodyMeasurementRepository.deleteByUserId(userId);
        }
        redisTemplate.delete("cache:dashboard:" + userId);
    }
}
