package com.barbellic.progression.internal.repository;

import com.barbellic.progression.internal.domain.WorkoutAnomalyOverride;
import com.barbellic.progression.internal.domain.WorkoutAnomalyOverrideId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WorkoutAnomalyOverrideRepository
    extends JpaRepository<WorkoutAnomalyOverride, WorkoutAnomalyOverrideId> {

    List<WorkoutAnomalyOverride> findByIdUserIdAndIdHevyWorkoutId(UUID userId, String hevyWorkoutId);

    List<WorkoutAnomalyOverride> findByIdUserIdAndIdExerciseKey(UUID userId, String exerciseKey);
}
