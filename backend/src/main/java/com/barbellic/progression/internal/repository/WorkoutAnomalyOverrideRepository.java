package com.barbellic.progression.internal.repository;

import com.barbellic.progression.internal.domain.WorkoutAnomalyOverride;
import com.barbellic.progression.internal.domain.WorkoutAnomalyOverrideId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface WorkoutAnomalyOverrideRepository
    extends JpaRepository<WorkoutAnomalyOverride, WorkoutAnomalyOverrideId> {

    List<WorkoutAnomalyOverride> findByIdUserIdAndIdHevyWorkoutId(UUID userId, String hevyWorkoutId);

    List<WorkoutAnomalyOverride> findByIdUserIdAndIdExerciseKey(UUID userId, String exerciseKey);

    @Modifying
    @Query("DELETE FROM WorkoutAnomalyOverride o WHERE o.id.userId = :userId")
    void deleteByUserId(@Param("userId") UUID userId);
}
