package com.barbellic.progression.internal.repository;

import com.barbellic.progression.internal.domain.WorkoutSet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkoutSetRepository extends JpaRepository<WorkoutSet, UUID> {

    public interface SessionBestProjection {
        Instant getStartedAt();
        BigDecimal getSessionBest();
    }

    public interface TopSetProjection {
        BigDecimal getWeightKg();
        Integer getReps();
        BigDecimal getRpe();
    }

    Optional<WorkoutSet> findByIdAndWorkoutUserId(UUID id, UUID userId);

    @Query(value = """
        SELECT MAX(ws.calculated_e1rm) AS session_best
        FROM workout_sets ws
        JOIN workouts w ON w.id = ws.workout_id
        WHERE w.user_id = :userId
          AND ws.exercise_id = :exerciseId
          AND w.started_at < :beforeStartedAt
          AND ws.is_anomaly = FALSE
          AND ws.calculated_e1rm IS NOT NULL
          AND ws.set_type IN ('NORMAL', 'FAILURE')
        GROUP BY w.id, w.started_at
        ORDER BY w.started_at DESC
        LIMIT 4
        """, nativeQuery = true)
    List<BigDecimal> findRecentSessionBestE1rm(
        @Param("userId") UUID userId,
        @Param("exerciseId") UUID exerciseId,
        @Param("beforeStartedAt") Instant beforeStartedAt
    );

    @Query(value = """
    SELECT MAX(ws.calculated_e1rm)
    FROM workout_sets ws
    JOIN workouts w ON w.id = ws.workout_id
    WHERE w.user_id = :userId
      AND ws.exercise_id = :exerciseId
      AND ws.is_anomaly = FALSE
      AND ws.calculated_e1rm IS NOT NULL
      AND ws.set_type <> 'WARMUP'
    """, nativeQuery = true)
    Optional<BigDecimal> findMaxNonAnomalousE1rm(
        @Param("userId") UUID userId,
        @Param("exerciseId") UUID exerciseId
    );

    @Query(value = """
    SELECT w.started_at AS startedAt, MAX(ws.calculated_e1rm) AS sessionBest
    FROM workout_sets ws
    JOIN workouts w ON w.id = ws.workout_id
    WHERE w.user_id = :userId
      AND ws.exercise_id = :exerciseId
      AND ws.is_anomaly = FALSE
      AND ws.calculated_e1rm IS NOT NULL
      AND ws.set_type <> 'WARMUP'
    GROUP BY w.id, w.started_at
    ORDER BY w.started_at DESC
    LIMIT :limit
    """, nativeQuery = true)
    List<SessionBestProjection> findRecentNonAnomalousSessionBests(
        @Param("userId") UUID userId,
        @Param("exerciseId") UUID exerciseId,
        @Param("limit") int limit
    );

    @Query(value = """
    SELECT ws.weight_kg AS weightKg, ws.reps AS reps, ws.rpe AS rpe
    FROM workout_sets ws
    JOIN workouts w ON w.id = ws.workout_id
    WHERE w.user_id = :userId
      AND ws.exercise_id = :exerciseId
      AND ws.is_anomaly = FALSE
      AND ws.calculated_e1rm IS NOT NULL
      AND ws.weight_kg IS NOT NULL
      AND ws.reps IS NOT NULL
      AND ws.set_type <> 'WARMUP'
    ORDER BY w.started_at DESC, ws.calculated_e1rm DESC
    LIMIT 1
    """, nativeQuery = true)
    Optional<TopSetProjection> findLatestNonAnomalousTopSet(
        @Param("userId") UUID userId,
        @Param("exerciseId") UUID exerciseId
    );
}
