CREATE TABLE hevy_workout_sync_state (
    user_id UUID NOT NULL,
    hevy_workout_id VARCHAR(100) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    synced_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, hevy_workout_id)
);