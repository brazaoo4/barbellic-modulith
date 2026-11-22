-- V5__init_progression_schema.sql

CREATE TABLE exercise_templates (
    id UUID PRIMARY KEY  DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    exercise_key VARCHAR(255) NOT NULL,
    hevy_template_id VARCHAR(100),
    title VARCHAR(255) NOT NULL,
    UNIQUE (user_id, exercise_key)
);

CREATE TABLE workouts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    hevy_workout_id VARCHAR(100) NOT NULL,
    title VARCHAR(255) NOT NULL,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    ended_at TIMESTAMP WITH TIME ZONE,
    total_volume_kg NUMERIC(12,2) NOT NULL DEFAULT 0,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, hevy_workout_id)
);
CREATE INDEX idx_workouts_user_started ON workouts(user_id, started_at DESC);

CREATE TABLE workout_sets (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workout_id UUID NOT NULL REFERENCES workouts(id) ON DELETE CASCADE,
    exercise_id UUID NOT NULL REFERENCES exercise_templates(id),
    exercise_index INT NOT NULL,
    set_index INT NOT NULL,
    set_type VARCHAR(20) NOT NULL,
    weight_kg NUMERIC(7,2),
    reps INT,
    rpe NUMERIC(3,1),
    duration_sec INT,
    distance_m NUMERIC(9,2),
    calculated_e1rm NUMERIC(7,2),
    is_anomaly BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE (workout_id, exercise_index, set_index)
);
CREATE INDEX idx_set_exercise_workout ON workout_sets(exercise_id, workout_id);

CREATE TABLE exercise_progression_states (
    user_id UUID NOT NULL,
    exercise_id UUID NOT NULL REFERENCES exercise_templates(id) ON DELETE CASCADE,
    best_e1rm_kg NUMERIC(7,2),
    trend_status VARCHAR(20) NOT NULL,
    suggested_next_weight_kg NUMERIC(7,2),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, exercise_id)
);

CREATE TABLE body_measurements (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL ,
    taken_at TIMESTAMP WITH TIME ZONE NOT NULL,
    weight_kg NUMERIC(5,2),
    body_fat NUMERIC(4,2),
    notes TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_body_measurements_user ON body_measurements(user_id, taken_at DESC);

-- Preserves manual anomaly confirmations across Hevy workout edits / re-syncs
CREATE TABLE workout_anomaly_overrides (
    user_id UUID NOT NULL ,
    hevy_workout_id VARCHAR(100) NOT NULL,
    exercise_key VARCHAR(255) NOT NULL,
    resolution VARCHAR(20) NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, hevy_workout_id, exercise_key)
);