package com.barbellic.progression.internal.repository;

import com.barbellic.progression.internal.domain.ExerciseProgressionState;
import com.barbellic.progression.internal.domain.ExerciseProgressionStateId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ExerciseProgressionStateRepository
    extends JpaRepository<ExerciseProgressionState, ExerciseProgressionStateId> {

    List<ExerciseProgressionState> findByIdUserId(UUID userId);
}
