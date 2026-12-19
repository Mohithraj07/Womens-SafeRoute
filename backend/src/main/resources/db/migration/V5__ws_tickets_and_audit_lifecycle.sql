-- V5: Single-Use Recipient WebSocket Tickets & Audit Key Lifecycle / Access Logging Extensions

CREATE TABLE recipient_ws_tickets (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    ticket_hmac VARCHAR(128) NOT NULL UNIQUE,
    recipient_session_id UUID NOT NULL REFERENCES recipient_access_sessions(id) ON DELETE CASCADE,
    share_id UUID NOT NULL REFERENCES location_shares(id) ON DELETE CASCADE,
    journey_id UUID NOT NULL REFERENCES journeys(id) ON DELETE CASCADE,
    contact_id UUID NOT NULL REFERENCES emergency_contacts(id) ON DELETE CASCADE,
    auth_version BIGINT NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_ws_tickets_session ON recipient_ws_tickets(recipient_session_id, expires_at);

ALTER TABLE audit_pseudonym_keys
    ADD COLUMN IF NOT EXISTS retired_at TIMESTAMPTZ;

ALTER TABLE audit_pseudonym_access_logs
    ADD COLUMN IF NOT EXISTS operation_type VARCHAR(64) NOT NULL DEFAULT 'REIDENTIFY',
    ADD COLUMN IF NOT EXISTS authorization_decision VARCHAR(32) NOT NULL DEFAULT 'DENIED',
    ADD COLUMN IF NOT EXISTS correlation_id VARCHAR(128);
