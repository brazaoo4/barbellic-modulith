package com.barbellic.progression.internal.repository;

import com.barbellic.progression.internal.domain.WorkoutAnomalyOverride;
import com.barbellic.progression.internal.domain.WorkoutAnomalyOverrideId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkoutAnomalyOverrideRepository
    extends JpaRepository<WorkoutAnomalyOverride, WorkoutAnomalyOverrideId> {
}
