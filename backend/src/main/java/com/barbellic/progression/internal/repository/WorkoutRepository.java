package com.barbellic.progression.internal.repository;

import com.barbellic.progression.internal.domain.Workout;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkoutRepository extends JpaRepository<Workout, UUID> {
    Optional<Workout> findByUserIdAndHevyWorkoutId(UUID userId, String hevyWorkoutId);
    Optional<Workout> findTopByUserIdOrderByStartedAtAsc(UUID userId);

    @EntityGraph(attributePaths = "sets")
    List<Workout> findByUserIdAndStartedAtGreaterThanEqualOrderByStartedAtDesc(UUID userId, Instant since);
}
