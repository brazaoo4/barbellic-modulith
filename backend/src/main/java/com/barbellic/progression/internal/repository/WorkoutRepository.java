package com.barbellic.progression.internal.repository;

import com.barbellic.progression.internal.domain.Workout;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkoutRepository extends JpaRepository<Workout, UUID> {

    interface WorkoutSummaryProjection {
        UUID getWorkoutId();
        String getTitle();
        Instant getStartedAt();
        @Nullable Instant getEndedAt();
        BigDecimal getTotalVolumeKg();
        int getTotalSets();
        int getExerciseCount();
        boolean isHasAnomalies();
    }

    Optional<Workout> findByUserIdAndHevyWorkoutId(UUID userId, String hevyWorkoutId);
    Optional<Workout> findByIdAndUserId(UUID id, UUID userId);

    @EntityGraph(attributePaths = "sets")
    Optional<Workout> findDetailedByIdAndUserId(UUID id, UUID userId);

    Optional<Workout> findTopByUserIdOrderByStartedAtAsc(UUID userId);

    @EntityGraph(attributePaths = "sets")
    List<Workout> findByUserIdAndStartedAtGreaterThanEqualOrderByStartedAtDesc(UUID userId, Instant since);

    @Query(
        value = """
            SELECT w.id AS workoutId,
                   w.title AS title,
                   w.started_at AS startedAt,
                   w.ended_at AS endedAt,
                   w.total_volume_kg AS totalVolumeKg,
                   CAST(COUNT(ws.id) AS INT) AS totalSets,
                   CAST(COUNT(DISTINCT ws.exercise_id) AS INT) AS exerciseCount,
                   COALESCE(BOOL_OR(ws.is_anomaly), FALSE) AS hasAnomalies
            FROM workouts w
            LEFT JOIN workout_sets ws ON ws.workout_id = w.id
            WHERE w.user_id = :userId
            GROUP BY w.id, w.title, w.started_at, w.ended_at, w.total_volume_kg
            ORDER BY w.started_at DESC
            """,
        countQuery = "SELECT COUNT(*) FROM workouts w WHERE w.user_id = :userId",
        nativeQuery = true
    )
    Page<WorkoutSummaryProjection> findWorkoutSummaries(@Param("userId") UUID userId, Pageable pageable);

    @Query(
        value = """
            SELECT w.id AS workoutId,
                   w.title AS title,
                   w.started_at AS startedAt,
                   w.ended_at AS endedAt,
                   w.total_volume_kg AS totalVolumeKg,
                   CAST(COUNT(ws.id) AS INT) AS totalSets,
                   CAST(COUNT(DISTINCT ws.exercise_id) AS INT) AS exerciseCount,
                   COALESCE(BOOL_OR(ws.is_anomaly), FALSE) AS hasAnomalies
            FROM workouts w
            LEFT JOIN workout_sets ws ON ws.workout_id = w.id
            WHERE w.user_id = :userId
              AND EXISTS (
                  SELECT 1 FROM workout_sets s
                  WHERE s.workout_id = w.id AND s.is_anomaly = TRUE
              ) = :hasAnomalies
            GROUP BY w.id, w.title, w.started_at, w.ended_at, w.total_volume_kg
            ORDER BY w.started_at DESC
            """,
        countQuery = """
            SELECT COUNT(*) FROM workouts w
            WHERE w.user_id = :userId
              AND EXISTS (
                  SELECT 1 FROM workout_sets s
                  WHERE s.workout_id = w.id AND s.is_anomaly = TRUE
              ) = :hasAnomalies
            """,
        nativeQuery = true
    )
    Page<WorkoutSummaryProjection> findWorkoutSummariesByAnomalyState(
        @Param("userId") UUID userId,
        @Param("hasAnomalies") boolean hasAnomalies,
        Pageable pageable
    );
}
