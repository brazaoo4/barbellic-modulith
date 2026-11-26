-- V8__enrich_workout_and_exercise_metadata.sql

ALTER TABLE workouts
    ADD COLUMN description TEXT;

ALTER TABLE exercise_templates
    ADD COLUMN muscle_group VARCHAR(64),
    ADD COLUMN equipment_category VARCHAR(64);

ALTER TABLE workout_sets
    ADD COLUMN exercise_notes TEXT,
    ADD COLUMN superset_id INT,
    ADD COLUMN rest_seconds INT;
