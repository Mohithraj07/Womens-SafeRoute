-- V3: Emergency Contacts, Phone Verifications, Consent Invitations, and Notification Dispatch Logs

CREATE TABLE emergency_contacts (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    owner_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    full_name VARCHAR(150) NOT NULL,
    relationship VARCHAR(50) NOT NULL,
    phone_number VARCHAR(32) NOT NULL,
    normalized_phone_number VARCHAR(32) NOT NULL,
    email VARCHAR(255),
    normalized_email VARCHAR(255),
    priority_tier VARCHAR(20) NOT NULL,
    priority_order INTEGER,
    verification_status VARCHAR(32) NOT NULL DEFAULT 'UNVERIFIED',
    verified_at TIMESTAMPTZ,
    consent_status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    consent_responded_at TIMESTAMPTZ,
    availability_status VARCHAR(32) NOT NULL DEFAULT 'AVAILABLE',
    notify_on_sos BOOLEAN NOT NULL DEFAULT TRUE,
    notify_on_journey BOOLEAN NOT NULL DEFAULT FALSE,
    notify_on_missed_checkin BOOLEAN NOT NULL DEFAULT TRUE,
    preferred_channel VARCHAR(20) NOT NULL DEFAULT 'SMS',
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT uq_emergency_contacts_id_owner UNIQUE (id, owner_user_id),
    CONSTRAINT uq_emergency_contacts_owner_phone UNIQUE (owner_user_id, normalized_phone_number),
    CONSTRAINT uq_emergency_contacts_owner_priority UNIQUE (owner_user_id, priority_order) DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT chk_contact_priority_tier CHECK (priority_tier IN ('PRIMARY', 'SECONDARY')),
    CONSTRAINT chk_contact_active_priority CHECK (
        (is_active = TRUE AND priority_order IS NOT NULL AND priority_order >= 1)
        OR (is_active = FALSE AND priority_order IS NULL)
    ),
    CONSTRAINT chk_contact_verification_status CHECK (
        verification_status IN ('UNVERIFIED', 'PENDING', 'VERIFIED', 'FAILED')
    ),
    CONSTRAINT chk_contact_consent_status CHECK (
        consent_status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'REVOKED')
    ),
    CONSTRAINT chk_contact_availability_status CHECK (
        availability_status IN ('AVAILABLE', 'BUSY', 'UNAVAILABLE', 'DO_NOT_DISTURB')
    ),
    CONSTRAINT chk_contact_preferred_channel CHECK (
        preferred_channel IN ('SMS', 'PUSH', 'EMAIL', 'ALL')
    )
);

CREATE INDEX idx_emergency_contacts_owner ON emergency_contacts(owner_user_id);
CREATE INDEX idx_emergency_contacts_owner_active_priority
    ON emergency_contacts(owner_user_id, is_active, priority_tier, priority_order);

CREATE TABLE contact_verifications (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    contact_id UUID NOT NULL,
    owner_user_id UUID NOT NULL,
    normalized_phone_number VARCHAR(32) NOT NULL,
    otp_hash VARCHAR(128) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    consumed_at TIMESTAMPTZ,
    resend_available_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT fk_contact_verif_owner_contact
        FOREIGN KEY (contact_id, owner_user_id)
        REFERENCES emergency_contacts(id, owner_user_id)
        ON DELETE CASCADE
);

CREATE INDEX idx_contact_verif_contact_active ON contact_verifications(contact_id, consumed_at);

CREATE TABLE contact_invitations (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    contact_id UUID NOT NULL,
    owner_user_id UUID NOT NULL,
    invitation_token_hash VARCHAR(128) NOT NULL UNIQUE,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    expires_at TIMESTAMPTZ NOT NULL,
    responded_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT fk_contact_inv_owner_contact
        FOREIGN KEY (contact_id, owner_user_id)
        REFERENCES emergency_contacts(id, owner_user_id)
        ON DELETE CASCADE,
    CONSTRAINT chk_contact_invitation_status CHECK (
        status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'EXPIRED', 'CANCELLED')
    )
);

CREATE INDEX idx_contact_inv_contact_status ON contact_invitations(contact_id, status);

CREATE TABLE notification_dispatch_logs (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    event_type VARCHAR(64) NOT NULL,
    channel VARCHAR(20) NOT NULL,
    destination_masked VARCHAR(255) NOT NULL,
    status VARCHAR(32) NOT NULL,
    provider_name VARCHAR(64) NOT NULL,
    sanitized_error_code VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_notif_dispatch_status CHECK (
        status IN ('QUEUED', 'MOCK_SENT', 'SENT', 'FAILED', 'SKIPPED_CHANNEL_UNAVAILABLE')
    )
);

CREATE INDEX idx_notif_dispatch_user_created ON notification_dispatch_logs(user_id, created_at DESC);
