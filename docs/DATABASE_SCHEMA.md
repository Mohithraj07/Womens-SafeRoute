# Database Schema

Database: PostgreSQL 16+ with PostGIS 3.4+ extension and `uuid-ossp`.
Migrations are managed exclusively by Flyway (`backend/src/main/resources/db/migration/`).
Hibernate `ddl-auto` is set to `validate`. All timestamps use `TIMESTAMPTZ` in UTC.

## Applied Migrations

### `V1__init_extensions_and_system_metadata.sql` (Verified Executed)
- Enables `uuid-ossp` and `postgis` extensions (verified `PostgreSQL 16.4`, `PostGIS 3.4`).
- Creates `system_metadata` table (`id UUID PK`, `key VARCHAR(128) UNIQUE NOT NULL`, `value TEXT NOT NULL`, `created_at TIMESTAMPTZ`, `updated_at TIMESTAMPTZ`).
- Seeds `schema.version = 1.0.0` (verified in `flyway_schema_history` and `system_metadata`).

### `V2__auth_and_users.sql` (Verified Executed)
- `roles` (`id UUID PK`, `name UNIQUE`, `description`, timestamps) — seeded with `USER`, `MODERATOR`, `ADMIN`.
- `users` (`id UUID PK`, `full_name`, `email`, `normalized_email UNIQUE`, `mobile_number`, `normalized_mobile_number UNIQUE`, `password_hash`, `account_status`, `email_verified`, `mobile_verified`, `terms_accepted`, `terms_accepted_at`, `last_login_at`, timestamps).
- `user_roles` (`user_id`, `role_id`, `assigned_at`, composite PK).
- `user_devices` (`id UUID PK`, `user_id`, `device_name`, `device_type`, `device_identifier_hash`, `last_seen_at`, `revoked_at`, timestamps).
- `refresh_tokens` (`id UUID PK`, `user_id`, `token_hash UNIQUE`, `token_family_id`, `device_id`, `expires_at`, `last_used_at`, `revoked_at`, `replaced_by_token_id`, timestamps).
- `otp_verifications` (`id UUID PK`, `user_id`, `destination`, `purpose`, `otp_hash`, `expires_at`, `attempts`, `consumed_at`, `resend_available_at`, timestamps).

---

## V6 Migration (`V6__phase4_5_safety_sos_and_notifications.sql`)
- `safety_factor_observations` extended with `verification_status`, `provenance`, `evidence_note`, `evidence_url`, `submitted_by_user_id`, `reviewed_by_user_id`, `reviewed_at`, `review_note`, and index `idx_safety_obs_geohash_status_exp`.
- `sos_events`: Stores SOS activations (`ACTIVE`, `CANCELLED`, `RESOLVED`), optional GPS coordinates, `evidence_hold_id`, and timestamps.
- `sos_notification_deliveries`: Per-contact, per-channel delivery tracking with unique `idempotency_key`, `status` (`MOCK_SENT`, `SENT`, `DELIVERED`, `FAILED`, etc.), `retry_count`, `next_retry_at`, and `confirmed_at`.
- `user_push_tokens`: Stores active push tokens per user and platform.
- `notification_dispatch_logs` extended with `sos_event_id`, `provider_message_id`, and `confirmed_at`.
