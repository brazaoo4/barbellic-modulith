package com.barbellic.progression.internal.repository;

import com.barbellic.progression.internal.domain.ExerciseTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ExerciseTemplateRepository extends JpaRepository<ExerciseTemplate, UUID> {
    Optional<ExerciseTemplate> findByUserIdAndExerciseKey(UUID userId, String exerciseKey);
    Optional<ExerciseTemplate> findByIdAndUserId(UUID id, UUID userId);
}
