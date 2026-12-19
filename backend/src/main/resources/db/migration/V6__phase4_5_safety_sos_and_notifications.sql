-- Phase 4 & 5: Safety Observation Verification/Provenance, SOS Events, Delivery Tracking & Push Tokens

ALTER TABLE safety_factor_observations
    ADD COLUMN IF NOT EXISTS verification_status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN IF NOT EXISTS provenance VARCHAR(120) NOT NULL DEFAULT 'COMMUNITY_SUBMISSION',
    ADD COLUMN IF NOT EXISTS evidence_note VARCHAR(500),
    ADD COLUMN IF NOT EXISTS evidence_url VARCHAR(500),
    ADD COLUMN IF NOT EXISTS submitted_by_user_id UUID,
    ADD COLUMN IF NOT EXISTS reviewed_by_user_id UUID,
    ADD COLUMN IF NOT EXISTS reviewed_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS review_note VARCHAR(500);

CREATE INDEX IF NOT EXISTS idx_safety_obs_geohash_status_exp
    ON safety_factor_observations (segment_geohash, verification_status, expires_at);

CREATE TABLE IF NOT EXISTS sos_events (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    journey_id UUID REFERENCES journeys(id) ON DELETE SET NULL,
    status VARCHAR(24) NOT NULL,
    trigger_source VARCHAR(32) NOT NULL,
    latitude DOUBLE PRECISION,
    longitude DOUBLE PRECISION,
    accuracy_meters DOUBLE PRECISION,
    note VARCHAR(500),
    cancel_reason VARCHAR(500),
    evidence_hold_id UUID,
    activated_at TIMESTAMPTZ NOT NULL,
    cancelled_at TIMESTAMPTZ,
    resolved_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_sos_events_user_activated
    ON sos_events (user_id, activated_at DESC);

CREATE INDEX IF NOT EXISTS idx_sos_events_status
    ON sos_events (status);

CREATE TABLE IF NOT EXISTS sos_notification_deliveries (
    id UUID PRIMARY KEY,
    sos_event_id UUID NOT NULL REFERENCES sos_events(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    contact_id UUID REFERENCES emergency_contacts(id) ON DELETE SET NULL,
    contact_name VARCHAR(150),
    channel VARCHAR(20) NOT NULL,
    destination_masked VARCHAR(255) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL UNIQUE,
    status VARCHAR(32) NOT NULL,
    retry_count INTEGER NOT NULL DEFAULT 0,
    next_retry_at TIMESTAMPTZ,
    provider_name VARCHAR(64) NOT NULL,
    provider_message_id VARCHAR(128),
    sanitized_error_code VARCHAR(128),
    confirmed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_sos_deliveries_event
    ON sos_notification_deliveries (sos_event_id, created_at ASC);

CREATE INDEX IF NOT EXISTS idx_sos_deliveries_retry
    ON sos_notification_deliveries (status, next_retry_at);

CREATE TABLE IF NOT EXISTS user_push_tokens (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    device_platform VARCHAR(20) NOT NULL,
    token VARCHAR(512) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_user_push_token UNIQUE (user_id, token)
);

ALTER TABLE notification_dispatch_logs
    ADD COLUMN IF NOT EXISTS sos_event_id UUID,
    ADD COLUMN IF NOT EXISTS provider_message_id VARCHAR(128),
    ADD COLUMN IF NOT EXISTS confirmed_at TIMESTAMPTZ;
