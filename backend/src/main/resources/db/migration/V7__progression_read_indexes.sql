-- V7__progression_read_indexes.sql

CREATE INDEX idx_workout_sets_workout_anomaly
    ON workout_sets(workout_id)
    WHERE is_anomaly = TRUE;
