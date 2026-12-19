-- V4: Phase 3 Journeys, Routing, Safety Observations, Deviation, OTP Outbox, Recipient Auth, WebSocket Fencing & Audit Pseudonymization

CREATE TABLE shedlock (
    name VARCHAR(64) PRIMARY KEY,
    lock_until TIMESTAMPTZ NOT NULL,
    locked_at TIMESTAMPTZ NOT NULL,
    locked_by VARCHAR(255) NOT NULL
);

CREATE TABLE safety_factor_observations (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    segment_geohash VARCHAR(32) NOT NULL,
    area_name VARCHAR(150),
    lighting_score DOUBLE PRECISION,
    cctv_score DOUBLE PRECISION,
    police_verified BOOLEAN NOT NULL DEFAULT FALSE,
    police_operational_24x7 BOOLEAN NOT NULL DEFAULT FALSE,
    police_public_accessible BOOLEAN NOT NULL DEFAULT FALSE,
    police_distance_meters DOUBLE PRECISION,
    hospital_verified BOOLEAN NOT NULL DEFAULT FALSE,
    hospital_operational_24x7 BOOLEAN NOT NULL DEFAULT FALSE,
    hospital_public_accessible BOOLEAN NOT NULL DEFAULT FALSE,
    hospital_distance_meters DOUBLE PRECISION,
    public_activity_score DOUBLE PRECISION,
    serious_hazard BOOLEAN NOT NULL DEFAULT FALSE,
    hazard_description VARCHAR(500),
    observed_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    source_type VARCHAR(32) NOT NULL DEFAULT 'OSM_VERIFIED',
    location geography(Point, 4326),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_safety_obs_geohash ON safety_factor_observations(segment_geohash);
CREATE INDEX idx_safety_obs_location ON safety_factor_observations USING GIST(location);

CREATE TABLE journeys (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    owner_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    status VARCHAR(24) NOT NULL DEFAULT 'PLANNED',
    origin_lat DOUBLE PRECISION NOT NULL,
    origin_lng DOUBLE PRECISION NOT NULL,
    origin_label VARCHAR(255),
    destination_lat DOUBLE PRECISION NOT NULL,
    destination_lng DOUBLE PRECISION NOT NULL,
    destination_label VARCHAR(255),
    origin_point geography(Point, 4326),
    destination_point geography(Point, 4326),
    selected_route_id UUID,
    deviation_count INTEGER NOT NULL DEFAULT 0,
    deviation_active BOOLEAN NOT NULL DEFAULT FALSE,
    last_deviation_alert_at TIMESTAMPTZ,
    incident_hold BOOLEAN NOT NULL DEFAULT FALSE,
    incident_hold_reason VARCHAR(255),
    started_at TIMESTAMPTZ,
    ended_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_journey_status CHECK (status IN ('PLANNED', 'ACTIVE', 'COMPLETED', 'CANCELLED'))
);

CREATE INDEX idx_journeys_owner_status ON journeys(owner_user_id, status);
CREATE INDEX idx_journeys_ended_at ON journeys(ended_at);

CREATE TABLE journey_routes (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    journey_id UUID NOT NULL REFERENCES journeys(id) ON DELETE CASCADE,
    provider_name VARCHAR(64) NOT NULL,
    route_profile VARCHAR(32) NOT NULL DEFAULT 'foot',
    route_geometry_geojson TEXT NOT NULL,
    route_line geography(LineString, 4326),
    distance_meters DOUBLE PRECISION NOT NULL,
    duration_seconds DOUBLE PRECISION NOT NULL,
    raw_safety_score NUMERIC(5,2) NOT NULL,
    normalized_time_score NUMERIC(5,2) NOT NULL,
    normalized_distance_score NUMERIC(5,2) NOT NULL,
    balanced_score NUMERIC(5,2) NOT NULL,
    confidence_score NUMERIC(4,2) NOT NULL,
    hazard_warning_required BOOLEAN NOT NULL DEFAULT FALSE,
    hazard_excluded BOOLEAN NOT NULL DEFAULT FALSE,
    missing_data_indicators TEXT,
    selected BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_journey_routes_journey ON journey_routes(journey_id);

CREATE TABLE location_updates (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    journey_id UUID NOT NULL REFERENCES journeys(id) ON DELETE CASCADE,
    owner_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    latitude DOUBLE PRECISION NOT NULL,
    longitude DOUBLE PRECISION NOT NULL,
    coordinates geography(Point, 4326),
    accuracy_meters DOUBLE PRECISION NOT NULL,
    speed_mps DOUBLE PRECISION,
    recorded_at TIMESTAMPTZ NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    qualifying_for_deviation BOOLEAN NOT NULL DEFAULT FALSE,
    distance_from_route_meters DOUBLE PRECISION,
    incident_hold BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_location_updates_journey_recorded ON location_updates(journey_id, recorded_at DESC);
CREATE INDEX idx_location_updates_recorded_at ON location_updates(recorded_at);

CREATE TABLE route_deviation_events (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    journey_id UUID NOT NULL REFERENCES journeys(id) ON DELETE CASCADE,
    owner_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    distance_meters DOUBLE PRECISION NOT NULL,
    consecutive_count INTEGER NOT NULL,
    event_status VARCHAR(32) NOT NULL,
    detected_at TIMESTAMPTZ NOT NULL,
    resolved_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_deviation_event_status CHECK (event_status IN ('DETECTED', 'RESOLVED_RETURNED_TO_ROUTE'))
);

CREATE INDEX idx_deviation_events_journey ON route_deviation_events(journey_id, detected_at DESC);

CREATE TABLE incident_evidence_holds (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    journey_id UUID NOT NULL REFERENCES journeys(id) ON DELETE CASCADE,
    owner_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    hold_type VARCHAR(32) NOT NULL,
    reason VARCHAR(255) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    retain_until TIMESTAMPTZ NOT NULL,
    released_at TIMESTAMPTZ,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_incident_hold_type CHECK (hold_type IN ('SOS', 'INCIDENT_REPORT', 'LEGAL_HOLD'))
);

CREATE INDEX idx_incident_holds_journey_active ON incident_evidence_holds(journey_id, active);

CREATE TABLE location_shares (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    journey_id UUID NOT NULL REFERENCES journeys(id) ON DELETE CASCADE,
    owner_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    contact_id UUID NOT NULL REFERENCES emergency_contacts(id) ON DELETE CASCADE,
    revocation_state VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    auth_version BIGINT NOT NULL DEFAULT 1,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_location_share_rev_state CHECK (revocation_state IN ('ACTIVE', 'REVOKING', 'REVOKED'))
);

CREATE INDEX idx_location_shares_journey ON location_shares(journey_id, revocation_state);

CREATE TABLE location_share_activation_tokens (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    share_id UUID NOT NULL REFERENCES location_shares(id) ON DELETE CASCADE,
    token_hmac VARCHAR(128) NOT NULL UNIQUE,
    active_challenge_id UUID,
    otp_hmac VARCHAR(128),
    hmac_key_id VARCHAR(64),
    otp_expires_at TIMESTAMPTZ,
    otp_attempts INTEGER NOT NULL DEFAULT 0,
    otp_resend_count INTEGER NOT NULL DEFAULT 0,
    last_otp_sent_at TIMESTAMPTZ,
    consumed_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_activation_tokens_share ON location_share_activation_tokens(share_id);

CREATE TABLE recipient_access_sessions (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    activation_token_id UUID NOT NULL UNIQUE REFERENCES location_share_activation_tokens(id) ON DELETE CASCADE,
    share_id UUID NOT NULL REFERENCES location_shares(id) ON DELETE CASCADE,
    contact_id UUID NOT NULL REFERENCES emergency_contacts(id) ON DELETE CASCADE,
    revocation_state VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    auth_version BIGINT NOT NULL DEFAULT 1,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_recipient_session_rev_state CHECK (revocation_state IN ('ACTIVE', 'REVOKING', 'REVOKED'))
);

CREATE INDEX idx_recipient_sessions_share ON recipient_access_sessions(share_id, revocation_state);

CREATE TABLE notification_outbox (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    activation_token_id UUID NOT NULL REFERENCES location_share_activation_tokens(id) ON DELETE CASCADE,
    challenge_id UUID NOT NULL UNIQUE,
    dispatch_idempotency_key UUID NOT NULL UNIQUE,
    otp_ciphertext TEXT,
    enc_key_id VARCHAR(64),
    dispatch_status VARCHAR(40) NOT NULL DEFAULT 'PENDING',
    retry_count INTEGER NOT NULL DEFAULT 0,
    next_retry_at TIMESTAMPTZ,
    locked_at TIMESTAMPTZ,
    provider_name VARCHAR(64),
    provider_message_id VARCHAR(128),
    provider_http_status INTEGER,
    provider_response_code VARCHAR(64),
    provider_accepted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_outbox_token_challenge UNIQUE (activation_token_id, challenge_id),
    CONSTRAINT chk_outbox_dispatch_status CHECK (
        dispatch_status IN (
            'PENDING', 'DISPATCHING', 'DISPATCH_COMMITTED',
            'DISPATCHED_PROVIDER_ACCEPTED', 'DISPATCH_STATUS_UNKNOWN',
            'CANCELLED_SUPERSEDED', 'FAILED_EXHAUSTED', 'FAILED_CRYPTO'
        )
    )
);

CREATE INDEX idx_outbox_status_retry ON notification_outbox(dispatch_status, next_retry_at);

CREATE TABLE revocation_watermark (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    current_event_id BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO revocation_watermark (id, current_event_id) VALUES (1, 0);

CREATE TABLE revocation_events (
    event_id BIGSERIAL PRIMARY KEY,
    target_type VARCHAR(20) NOT NULL CHECK (target_type IN ('RSID', 'SHARE', 'JOURNEY', 'CONTACT')),
    target_id UUID NOT NULL,
    new_auth_version BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_revocation_events_target ON revocation_events(target_type, target_id, event_id DESC);

CREATE TABLE ws_gateway_leases (
    gateway_id VARCHAR(128) PRIMARY KEY,
    fencing_epoch BIGINT NOT NULL,
    lease_state VARCHAR(32) NOT NULL,
    lease_expires_at TIMESTAMPTZ NOT NULL,
    min_required_event_id BIGINT NOT NULL DEFAULT 0,
    ack_revocation_event_id BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_gw_lease_state CHECK (
        lease_state IN (
            'REGISTERING', 'ACTIVE', 'LEASE_EXPIRED', 'FENCING_IN_PROGRESS',
            'FORWARDING_DISABLED', 'CONNECTIONS_TERMINATED', 'FENCED', 'UNKNOWN'
        )
    )
);

CREATE TABLE ws_edge_leases (
    edge_id VARCHAR(128) PRIMARY KEY,
    fencing_epoch BIGINT NOT NULL,
    lease_state VARCHAR(32) NOT NULL,
    lease_expires_at TIMESTAMPTZ NOT NULL,
    min_required_event_id BIGINT NOT NULL DEFAULT 0,
    ack_revocation_event_id BIGINT NOT NULL DEFAULT 0,
    active_connections INTEGER NOT NULL DEFAULT 0,
    route_present BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_edge_lease_state CHECK (
        lease_state IN (
            'REGISTERING', 'ACTIVE', 'LEASE_EXPIRED', 'FENCING_IN_PROGRESS',
            'FORWARDING_DISABLED', 'CONNECTIONS_TERMINATED', 'FENCED', 'UNKNOWN'
        )
    )
);

CREATE TABLE audit_pseudonym_keys (
    key_id VARCHAR(64) PRIMARY KEY,
    encrypted_key_material TEXT NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    retain_until TIMESTAMPTZ,
    destroyed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE audit_pseudonym_access_logs (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    key_id VARCHAR(64) NOT NULL,
    actor_id UUID NOT NULL,
    procedure_reference VARCHAR(128) NOT NULL,
    reason VARCHAR(255) NOT NULL,
    accessed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE recipient_access_audit_logs (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    share_id UUID NOT NULL,
    owner_user_ref VARCHAR(128) NOT NULL,
    contact_ref VARCHAR(128) NOT NULL,
    pseudonymized BOOLEAN NOT NULL DEFAULT FALSE,
    pseudonym_key_id VARCHAR(64),
    event_type VARCHAR(64) NOT NULL,
    prev_record_hash VARCHAR(128) NOT NULL,
    record_hash VARCHAR(128) NOT NULL,
    retain_until TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_recipient_audit_share ON recipient_access_audit_logs(share_id, created_at DESC);
