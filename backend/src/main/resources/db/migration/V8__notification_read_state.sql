-- Add read state tracking for user notification delivery history
ALTER TABLE sos_notification_deliveries
    ADD COLUMN IF NOT EXISTS read_at TIMESTAMPTZ NULL;

CREATE INDEX IF NOT EXISTS idx_sos_deliveries_user_unread
    ON sos_notification_deliveries (user_id, read_at)
    WHERE read_at IS NULL;
