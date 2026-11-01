CREATE TABLE hevy_connections (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL UNIQUE REFERENCES app_users(id) ON DELETE CASCADE,
    auth_type VARCHAR(30) NOT NULL, -- 'OAUTH_CREDENTIALS', 'PRO_API_KEY', 'CSV_IMPORT'
    connection_status VARCHAR(30) NOT NULL, -- 'CONNECTED', 'NEEDS_REAUTH', 'DISCONNECTED'
    hevy_user_id VARCHAR(100),
    last_synced_at TIMESTAMP WITH TIME ZONE,
    error_message TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL  DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL  DEFAULT NOW()
);

CREATE INDEX idx_hevy_connections_status ON hevy_connections(connection_status);