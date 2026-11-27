package com.barbellic.progression.internal.repository;

import com.barbellic.progression.internal.domain.WorkoutSet;
import org.jspecify.annotations.Nullable;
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

    interface LatestExerciseTopSetProjection {
        UUID getExerciseId();
        @Nullable BigDecimal getTopWeightKg();
        @Nullable Integer getTopReps();
    }

    interface ExerciseActivityProjection {
        UUID getExerciseId();
        int getTotalSessions();
        int getRecentSessions();
        @Nullable Instant getLastPerformedAt();
    }

    interface ExerciseSessionHistoryProjection {
        UUID getWorkoutId();
        String getHevyWorkoutId();
        String getWorkoutTitle();
        Instant getStartedAt();
        @Nullable BigDecimal getBestE1rmKg();
        @Nullable BigDecimal getTopWeightKg();
        @Nullable Integer getTopReps();
        BigDecimal getExerciseVolumeKg();
        boolean isAnomalous();
    }

    Optional<WorkoutSet> findByIdAndWorkoutUserId(UUID id, UUID userId);

    List<WorkoutSet> findByWorkoutUserIdAndExerciseId(UUID userId, UUID exerciseId);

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
      AND ws.weight_kg IS NOT NULL
      AND ws.reps IS NOT NULL
      AND ws.set_type <> 'WARMUP'
    ORDER BY w.started_at DESC, ws.weight_kg DESC NULLS LAST, ws.reps DESC NULLS LAST, ws.set_index ASC
    LIMIT 1
    """, nativeQuery = true)
    Optional<TopSetProjection> findLatestNonAnomalousTopSet(
        @Param("userId") UUID userId,
        @Param("exerciseId") UUID exerciseId
    );

    @Query(value = """
    SELECT ws.exercise_id AS exerciseId,
           CAST(COUNT(DISTINCT w.id) AS INT) AS totalSessions,
           CAST(COUNT(DISTINCT w.id) FILTER (WHERE w.started_at >= :recentCutoff) AS INT) AS recentSessions,
           MAX(w.started_at) AS lastPerformedAt
    FROM workout_sets ws
    JOIN workouts w ON w.id = ws.workout_id
    WHERE w.user_id = :userId
      AND ws.is_anomaly = FALSE
    GROUP BY ws.exercise_id
    """, nativeQuery = true)
    List<ExerciseActivityProjection> findExerciseActivityStatsByUserId(
        @Param("userId") UUID userId,
        @Param("recentCutoff") Instant recentCutoff
    );

    @Query(value = """
    SELECT DISTINCT ON (ws.exercise_id)
           ws.exercise_id AS exerciseId,
           ws.weight_kg AS topWeightKg,
           ws.reps AS topReps
    FROM workout_sets ws
    JOIN workouts w ON w.id = ws.workout_id
    WHERE w.user_id = :userId
      AND ws.is_anomaly = FALSE
      AND ws.set_type <> 'WARMUP'
    ORDER BY ws.exercise_id,
             w.started_at DESC,
             ws.calculated_e1rm DESC NULLS LAST,
             ws.weight_kg DESC NULLS LAST,
             ws.reps DESC NULLS LAST,
             ws.set_index ASC
    """, nativeQuery = true)
    List<LatestExerciseTopSetProjection> findLatestNonAnomalousTopSetsByUserId(
        @Param("userId") UUID userId
    );

    @Query(value = """
        WITH per_workout AS (
            SELECT w.id AS workoutId,
                   w.hevy_workout_id AS hevyWorkoutId,
                   w.title AS workoutTitle,
                   w.started_at AS startedAt,
                   MAX(ws.calculated_e1rm) FILTER (WHERE ws.set_type <> 'WARMUP') AS bestE1rmKg,
                   COALESCE(
                       SUM(ws.weight_kg * ws.reps) FILTER (
                           WHERE ws.set_type <> 'WARMUP' AND ws.weight_kg IS NOT NULL AND ws.reps IS NOT NULL
                       ),
                       0
                   ) AS exerciseVolumeKg,
                   COALESCE(BOOL_OR(ws.is_anomaly), FALSE) AS anomalous
            FROM workout_sets ws
            JOIN workouts w ON w.id = ws.workout_id
            WHERE w.user_id = :userId
              AND ws.exercise_id = :exerciseId
            GROUP BY w.id, w.hevy_workout_id, w.title, w.started_at
            ORDER BY w.started_at DESC
            LIMIT :limit
        ),
        top_sets AS (
            SELECT DISTINCT ON (ws.workout_id)
                   ws.workout_id AS workoutId,
                   ws.weight_kg AS topWeightKg,
                   ws.reps AS topReps
            FROM workout_sets ws
            JOIN per_workout pw ON pw.workoutId = ws.workout_id
            WHERE ws.exercise_id = :exerciseId
              AND ws.set_type <> 'WARMUP'
            ORDER BY ws.workout_id,
                     ws.calculated_e1rm DESC NULLS LAST,
                     ws.weight_kg DESC NULLS LAST,
                     ws.reps DESC NULLS LAST,
                     ws.set_index ASC
        )
        SELECT pw.workoutId AS workoutId,
               pw.hevyWorkoutId AS hevyWorkoutId,
               pw.workoutTitle AS workoutTitle,
               pw.startedAt AS startedAt,
               pw.bestE1rmKg AS bestE1rmKg,
               ts.topWeightKg AS topWeightKg,
               ts.topReps AS topReps,
               pw.exerciseVolumeKg AS exerciseVolumeKg,
               pw.anomalous AS anomalous
        FROM per_workout pw
        LEFT JOIN top_sets ts ON ts.workoutId = pw.workoutId
        ORDER BY pw.startedAt DESC
        """, nativeQuery = true)
    List<ExerciseSessionHistoryProjection> findExerciseSessionHistory(
        @Param("userId") UUID userId,
        @Param("exerciseId") UUID exerciseId,
        @Param("limit") int limit
    );
}
