-- V6__init_notification_schema.sql

CREATE TABLE notification_connections (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
  channel_type VARCHAR(30) NOT NULL,
  external_identifier TEXT,
  enabled BOOLEAN NOT NULL,
  linked_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
  created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
  UNIQUE (user_id, channel_type)
);
CREATE INDEX idx_notification_connections_channel_identifier
    ON notification_connections(channel_type, external_identifier);