# 06 — Database, Migrations, Configuration, and Infrastructure

This guide explains how **PostgreSQL 16 + PostGIS 3.4**, **Redis 7**, **Flyway (`V1`–`V7`)**, **Spring Boot (`application.yml`, `pom.xml`)**, **Docker/Nginx/GraphHopper/Prometheus**, and **helper scripts** store and protect SafeRoute data.

---

## 1. Why PostgreSQL, PostGIS, and Redis?

- **PostgreSQL 16:** Provides ACID transactions, `FOR UPDATE` pessimistic row locks (critical for contact limits, refresh token reuse detection, and OTP attempts), and strict SQL constraints.
- **PostGIS 3.4:** Extends PostgreSQL with `geography(Point, 4326)` and `geography(LineString, 4326)` spatial types plus `GIST` spatial indexes (`idx_safety_obs_location`) for accurate Earth-surface coordinates.
- **Redis 7:** High-speed in-memory store used for atomic Lua rate-limiting counters, the global `1,050 ms` Nominatim upstream throttle, and temporary 15-minute latest-location caching (`journey:latest:{id}`).

---

## 2. Flyway Migrations (`backend/src/main/resources/db/migration/` — 7 files)

Flyway executes each SQL script in strict version order (`V1` -> `V7`) and records checksums in `flyway_schema_history`, ensuring schema consistency across local dev, CI, and staging.

| Migration | What It Creates / Changes | Why Required | Primary Module |
|---|---|---|---|
| `V1__init_extensions_and_system_metadata.sql` | Enables `uuid-ossp` & `postgis`; creates `system_metadata` (`key` UNIQUE, `value`). | Enables UUID PKs and PostGIS spatial types. | Core Infrastructure |
| `V2__auth_and_users.sql` | Creates `roles` (seeds `USER`, `MODERATOR`, `ADMIN`), `users`, `user_roles`, `user_devices`, `refresh_tokens`, `otp_verifications`. | User identity, RBAC, device tracking, refresh token family rotation, and auth OTPs. | `auth`, `users` |
| `V3__emergency_contacts.sql` | Creates `emergency_contacts` (composite unique `(id, owner_user_id)`, deferrable unique `(owner_user_id, priority_order)`), `contact_verifications`, `contact_invitations`, `notification_dispatch_logs`. | Contact management, phone OTP verification, consent invites, and mock/audit dispatch logs. | `contacts`, `notifications` |
| `V4__phase3_journeys_routing_safety_and_fencing.sql` | Creates `shedlock`, `safety_factor_observations` (PostGIS `Point` + GIST), `journeys`, `journey_routes` (`LineString`), `location_updates`, `route_deviation_events`, `incident_evidence_holds`, `location_shares`, `location_share_activation_tokens`, `recipient_access_sessions`, `notification_outbox`, `revocation_watermark` (singleton `id=1`), `revocation_events`, `ws_gateway_leases`, `ws_edge_leases`, `audit_pseudonym_keys`, `audit_pseudonym_access_logs`, `recipient_access_audit_logs`. | Core Phase 3 routing, safety observations, journey tracking, deviation, 90d holds, recipient outbox, multi-node WS fencing, and hash-chained audits. | `journeys`, `routing`, `safety`, `incidents`, `location`, `notifications`, `audit` |
| `V5__ws_tickets_and_audit_lifecycle.sql` | Creates `recipient_ws_tickets` (`ticket_hmac` UNIQUE); adds `retired_at` to `audit_pseudonym_keys` and `operation_type`, `authorization_decision`, `correlation_id` to `audit_pseudonym_access_logs`. | Replaces JWTs in WS URLs with 60s single-use tickets; tracks KMS key retirement and re-id decisions. | `location`, `audit` |
| `V6__phase4_5_safety_sos_and_notifications.sql` | Adds `verification_status` (`PENDING` default), `provenance`, evidence & review columns to `safety_factor_observations`; creates `sos_events`, `sos_notification_deliveries`, `user_push_tokens`; links `notification_dispatch_logs.sos_event_id`. | Observation moderation workflow, durable SOS events, idempotent multi-channel deliveries + retries, and push tokens. | `safety`, `sos` |
| `V7__local_osm_pbf_safety_import.sql` | Adds `source_osm_id`, `dataset_name`, `lat/lng` + partial unique index `(provenance, source_osm_id)` to `safety_factor_observations`; creates `safety_import_runs`. | Enables deduplicated, resumable local `.osm.pbf` safety feature imports. | `safety` |

---

## 3. Database Relationship Diagram (Core Domain Tables)

```mermaid
erDiagram
    users ||--o{ user_devices : "owns"
    users ||--o{ refresh_tokens : "sessions"
    users ||--o{ otp_verifications : "auth OTPs"
    users ||--o{ emergency_contacts : "max 10 active"
    users ||--o{ journeys : "plans/tracks"
    users ||--o{ sos_events : "triggers"
    emergency_contacts ||--o{ contact_verifications : "phone OTP"
    emergency_contacts ||--o{ contact_invitations : "consent invite"
    emergency_contacts ||--o{ location_shares : "authorized recipient"
    journeys ||--o{ journey_routes : "scored candidates"
    journeys ||--o{ location_updates : "GPS points"
    journeys ||--o{ route_deviation_events : "off-route alerts"
    journeys ||--o{ incident_evidence_holds : "90d SOS hold"
    journeys ||--o{ location_shares : "live shares"
    location_shares ||--o{ location_share_activation_tokens : "token + OTP"
    location_shares ||--o{ recipient_access_sessions : "recipient JWT"
    location_share_activation_tokens ||--o{ notification_outbox : "AES-GCM SMS"
    recipient_access_sessions ||--o{ recipient_ws_tickets : "60s WS ticket"
    sos_events ||--o{ sos_notification_deliveries : "SMS/Email/Push"
```

---

## 4. Key Tables Summary (29 Application Tables + `shedlock` & `system_metadata`)

- **Identity & Sessions:** `users`, `roles`, `user_roles`, `user_devices`, `refresh_tokens`, `otp_verifications`.
- **Emergency Contacts:** `emergency_contacts`, `contact_verifications`, `contact_invitations`.
- **Safety Intelligence:** `safety_factor_observations`, `safety_import_runs`.
- **Journeys & Incidents:** `journeys`, `journey_routes`, `location_updates`, `route_deviation_events`, `incident_evidence_holds`.
- **Live Sharing & Multi-Node Fencing:** `location_shares`, `location_share_activation_tokens`, `recipient_access_sessions`, `recipient_ws_tickets`, `revocation_watermark`, `revocation_events`, `ws_gateway_leases`, `ws_edge_leases`.
- **SOS & Notifications:** `sos_events`, `sos_notification_deliveries`, `user_push_tokens`, `notification_outbox`, `notification_dispatch_logs`.
- **Audit & Scheduling:** `recipient_access_audit_logs`, `audit_pseudonym_keys`, `audit_pseudonym_access_logs`, `shedlock`, `system_metadata`.

---

## 5. Configuration, Docker, Infrastructure & Scripts

### Backend Config (`backend/src/main/resources/application.yml` & `backend/pom.xml`)
- **`application.yml`:** Configures HikariCP (`max=20`, UTC), Hibernate `ddl-auto: validate` (Flyway owns DDL), `open-in-view: false`, Redis, Actuator (`/actuator/health`), Swagger (`SWAGGER_ENABLED`), and `saferoute.*` properties (JWT 15m/7d, OTP 300s/5 attempts/60s cooldown, `deviation` 75m/65m/3 readings/50m/60s/120s, `retention` 24h GPS purge / 15m cron / 26h dead-man, `routing` `dev-mock` default or `graphhopper`, `fencing` `local` or `http`, `environment` `development`).
- **`pom.xml`:** Spring Boot `3.4.3`, Java `21`, `hibernate-spatial`, `flyway-database-postgresql`, `shedlock-spring` (`5.16.0`), `jjwt` (`0.12.6`), `springdoc-openapi` (`2.8.5`), `testcontainers` (`1.21.4`).

### Docker & Infrastructure (`docker-compose*.yml`, `infrastructure/`, `.env.example`)
- **`docker-compose.yml`:** Dev compose running `postgis/postgis:16-3.4` (`5433:5432`), `redis:7-alpine` (`6379`), `israelhikingmap/graphhopper:11.0` (`127.0.0.1:8989`, 4g RAM), `backend` (`8080`), and `web` (`5173:80`). *(Note: `.pre-backend-graphhopper.bak` and `.pre-graphhopper.bak` are earlier compose backups.)*
- **`docker-compose.staging.yml`:** Hardened staging/prod template on an `internal` bridge network (exposing only `web` `:80`), mandatory env secrets (`:?required`), `COOKIE_SECURE=true`, `SWAGGER_ENABLED=false`, `OTP_DEV_EXPOSE=false`, HTTP KMS/SMS/Fencing, and GraphHopper `9.1`.
- **`infrastructure/graphhopper/config.yml`:** Configures `foot` & `car` profiles over `/data/osm/india-region.osm.pbf` with `graph-cache` on `:8989`. *(Note: `.pre-gh11.bak` is a prior config backup.)*
- **`infrastructure/postgres/{init.sql,staging-roles.sql}`:** Enables extensions and creates least-privilege `saferoute_app` role.
- **`infrastructure/redis/redis-staging.conf`:** Enables AOF persistence, `256mb` `noeviction`, and disables `FLUSHALL`/`FLUSHDB`/`DEBUG`.
- **`infrastructure/monitoring/{prometheus.yml,alert-rules.yml}`:** Scrapes `/actuator/metrics` every 15s and alerts on `SafeRouteGpsRetentionStalled` or `SafeRouteBackendDown`.
- **`.env.example` & `.gitignore`:** `.env.example` documents all required environment variables without exposing real credentials; `.gitignore` keeps `.env`, keys, build directories, `backups/`, and `*.osm.pbf` out of Git.

### Operations & Dev Scripts (`scripts/` — 9 files)
- `start-dev.sh` / `stop-dev.sh`: Start/stop Postgres & Redis containers.
- `backup-postgres.sh` / `restore-postgres.sh`: Compressed `pg_dump -Fc` (with optional AES-256-CBC encryption + SHA-256 verification) and clean PostGIS restore.
- `dev-create-admin.sh` / `dev-promote-admin.sh`: `APP_ENV=development`-only CLI wrappers running `dev-admin-bootstrap` / `dev-admin-promote`.
- `dev-register-user.sh`: Registers and OTP-verifies a synthetic dev user.
- `dev-reset-user-data.sh`: `APP_ENV=development`-only transactional user-data reset (`--dry-run` / `--execute` requiring `'DELETE ALL USER DATA'` + backup) that preserves imported OSM safety observations and Flyway history.
- `import-india-osm.sh`: Downloads Geofabrik `southern-zone-latest.osm.pbf` and builds the GraphHopper cache.
