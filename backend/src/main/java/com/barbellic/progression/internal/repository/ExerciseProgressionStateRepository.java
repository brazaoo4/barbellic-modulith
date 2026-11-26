package com.barbellic.progression.internal.repository;

import com.barbellic.progression.internal.domain.ExerciseProgressionState;
import com.barbellic.progression.internal.domain.ExerciseProgressionStateId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ExerciseProgressionStateRepository
    extends JpaRepository<ExerciseProgressionState, ExerciseProgressionStateId> {

    List<ExerciseProgressionState> findByIdUserId(UUID userId);

    @Modifying
    @Query("DELETE FROM ExerciseProgressionState s WHERE s.id.userId = :userId")
    void deleteByUserId(@Param("userId") UUID userId);
}
