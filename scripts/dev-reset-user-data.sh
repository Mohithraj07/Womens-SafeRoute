#!/usr/bin/env bash
set -euo pipefail

# Development-only User Account & Personal Data Reset Script
# Preserves imported OSM safety observations, shared safety infrastructure,
# roles, Flyway migration history, and GraphHopper data.
#
# Usage:
#   ./scripts/dev-reset-user-data.sh --dry-run
#   ./scripts/dev-reset-user-data.sh --execute

APP_ENV_VAL="${APP_ENV:-development}"
if [ "$APP_ENV_VAL" != "development" ]; then
  echo "[dev-reset-user-data] REFUSED: User data reset is strictly restricted to APP_ENV=development (got '$APP_ENV_VAL')." >&2
  exit 1
fi

MODE="${1:---dry-run}"
if [ "$MODE" != "--dry-run" ] && [ "$MODE" != "--execute" ]; then
  echo "Usage: $0 [--dry-run | --execute]" >&2
  exit 1
fi

PG_CONTAINER="${PG_CONTAINER:-womens-saferoute-postgres-1}"
REDIS_CONTAINER="${REDIS_CONTAINER:-womens-saferoute-redis-1}"
DB_USER="${DB_USERNAME:-saferoute}"
DB_NAME="${DB_NAME:-saferoute}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

echo "=== SafeRoute User Data Reset ($MODE) ==="
echo "Environment: $APP_ENV_VAL"
echo "Postgres container: $PG_CONTAINER ($DB_NAME)"
echo "Redis container: $REDIS_CONTAINER"
echo

# 1. Dry-run preview (always executed first)
docker exec -i "$PG_CONTAINER" psql -U "$DB_USER" -d "$DB_NAME" <<'SQL'
SELECT 'DELETE: users' AS action, COUNT(*) AS rows FROM users
UNION ALL SELECT 'DELETE: user_roles', COUNT(*) FROM user_roles
UNION ALL SELECT 'DELETE: user_devices', COUNT(*) FROM user_devices
UNION ALL SELECT 'DELETE: user_push_tokens', COUNT(*) FROM user_push_tokens
UNION ALL SELECT 'DELETE: refresh_tokens', COUNT(*) FROM refresh_tokens
UNION ALL SELECT 'DELETE: otp_verifications', COUNT(*) FROM otp_verifications
UNION ALL SELECT 'DELETE: emergency_contacts', COUNT(*) FROM emergency_contacts
UNION ALL SELECT 'DELETE: contact_verifications', COUNT(*) FROM contact_verifications
UNION ALL SELECT 'DELETE: contact_invitations', COUNT(*) FROM contact_invitations
UNION ALL SELECT 'DELETE: journeys', COUNT(*) FROM journeys
UNION ALL SELECT 'DELETE: journey_routes', COUNT(*) FROM journey_routes
UNION ALL SELECT 'DELETE: location_updates', COUNT(*) FROM location_updates
UNION ALL SELECT 'DELETE: route_deviation_events', COUNT(*) FROM route_deviation_events
UNION ALL SELECT 'DELETE: incident_evidence_holds', COUNT(*) FROM incident_evidence_holds
UNION ALL SELECT 'DELETE: location_shares', COUNT(*) FROM location_shares
UNION ALL SELECT 'DELETE: location_share_activation_tokens', COUNT(*) FROM location_share_activation_tokens
UNION ALL SELECT 'DELETE: recipient_access_sessions', COUNT(*) FROM recipient_access_sessions
UNION ALL SELECT 'DELETE: recipient_ws_tickets', COUNT(*) FROM recipient_ws_tickets
UNION ALL SELECT 'DELETE: notification_outbox', COUNT(*) FROM notification_outbox
UNION ALL SELECT 'DELETE: sos_events', COUNT(*) FROM sos_events
UNION ALL SELECT 'DELETE: sos_notification_deliveries', COUNT(*) FROM sos_notification_deliveries
UNION ALL SELECT 'DELETE: notification_dispatch_logs', COUNT(*) FROM notification_dispatch_logs
UNION ALL SELECT 'DELETE: recipient_access_audit_logs', COUNT(*) FROM recipient_access_audit_logs
UNION ALL SELECT 'DELETE: audit_pseudonym_access_logs', COUNT(*) FROM audit_pseudonym_access_logs
UNION ALL SELECT 'DELETE: revocation_events', COUNT(*) FROM revocation_events
UNION ALL SELECT 'DELETE: community safety_factor_observations', COUNT(*) FROM safety_factor_observations WHERE provenance NOT IN ('OSM_PBF_LOCAL', 'OSM_OVERPASS')
UNION ALL SELECT 'PRESERVE: OSM safety_factor_observations', COUNT(*) FROM safety_factor_observations WHERE provenance IN ('OSM_PBF_LOCAL', 'OSM_OVERPASS')
UNION ALL SELECT 'PRESERVE & ANONYMIZE: safety_import_runs', COUNT(*) FROM safety_import_runs
UNION ALL SELECT 'PRESERVE: roles', COUNT(*) FROM roles
UNION ALL SELECT 'PRESERVE: flyway_schema_history', COUNT(*) FROM flyway_schema_history;
SQL

echo
echo "User-specific Redis keys matching ratelimit:* :"
docker exec "$REDIS_CONTAINER" redis-cli --scan --pattern 'ratelimit:*' | wc -l | awk '{print "  ratelimit:* keys =", $1}'

if [ "$MODE" = "--dry-run" ]; then
  echo
  echo "[DRY-RUN COMPLETE] No database records or Redis keys were modified."
  exit 0
fi

# 2. Require exact confirmation phrase
echo
read -r -p "Type 'DELETE ALL USER DATA' to confirm permanent deletion of all user accounts and personal data: " CONFIRM
if [ "$CONFIRM" != "DELETE ALL USER DATA" ]; then
  echo "[dev-reset-user-data] Aborted: exact confirmation phrase not provided." >&2
  exit 1
fi

# 3. Create PostgreSQL backup before deletion
echo
echo "Creating pre-reset PostgreSQL backup..."
"$SCRIPT_DIR/backup-postgres.sh"

# 4. Transactional PostgreSQL reset (explicit DELETEs, no TRUNCATE)
echo
echo "Executing transactional PostgreSQL user-data deletion..."
docker exec -i "$PG_CONTAINER" psql -v ON_ERROR_STOP=1 -U "$DB_USER" -d "$DB_NAME" <<'SQL'
BEGIN;

-- Recipient & live-sharing records
DELETE FROM recipient_ws_tickets;
DELETE FROM recipient_access_sessions;
DELETE FROM notification_outbox;
DELETE FROM location_share_activation_tokens;
DELETE FROM location_shares;
DELETE FROM revocation_events;
DELETE FROM audit_pseudonym_access_logs;
DELETE FROM recipient_access_audit_logs;

-- SOS & notifications
DELETE FROM sos_notification_deliveries;
DELETE FROM sos_events;
DELETE FROM notification_dispatch_logs;

-- Journeys, GPS & incident holds
DELETE FROM incident_evidence_holds;
DELETE FROM route_deviation_events;
DELETE FROM location_updates;
DELETE FROM journey_routes;
DELETE FROM journeys;

-- Contacts & consent
DELETE FROM contact_invitations;
DELETE FROM contact_verifications;
DELETE FROM emergency_contacts;

-- User-submitted safety observations only (preserve all imported OSM observations)
DELETE FROM safety_factor_observations
WHERE provenance NOT IN ('OSM_PBF_LOCAL', 'OSM_OVERPASS');

-- Scrub user-ID references on preserved OSM observations and import runs
UPDATE safety_factor_observations
SET submitted_by_user_id = NULL,
    reviewed_by_user_id = NULL
WHERE provenance IN ('OSM_PBF_LOCAL', 'OSM_OVERPASS');

UPDATE safety_import_runs
SET initiated_by_user_id = '00000000-0000-0000-0000-000000000000';

-- Auth, credentials, sessions, devices & user accounts
DELETE FROM otp_verifications;
DELETE FROM refresh_tokens;
DELETE FROM user_devices;
DELETE FROM user_push_tokens;
DELETE FROM user_roles;
DELETE FROM users;

COMMIT;
SQL

# 5. Selective Redis cleanup (preserve shared Nominatim throttle/cache keys)
echo
echo "Cleaning user-specific Redis keys (ratelimit:*) without FLUSHDB..."
docker exec "$REDIS_CONTAINER" sh -c 'redis-cli --scan --pattern "ratelimit:*" | xargs -r redis-cli DEL >/dev/null || true'

# 6. Post-reset verification
echo
echo "Post-reset verification:"
docker exec -i "$PG_CONTAINER" psql -U "$DB_USER" -d "$DB_NAME" <<'SQL'
SELECT 'users' AS table_name, COUNT(*) AS remaining FROM users
UNION ALL SELECT 'user_roles', COUNT(*) FROM user_roles
UNION ALL SELECT 'refresh_tokens', COUNT(*) FROM refresh_tokens
UNION ALL SELECT 'otp_verifications', COUNT(*) FROM otp_verifications
UNION ALL SELECT 'emergency_contacts', COUNT(*) FROM emergency_contacts
UNION ALL SELECT 'journeys', COUNT(*) FROM journeys
UNION ALL SELECT 'location_updates', COUNT(*) FROM location_updates
UNION ALL SELECT 'sos_events', COUNT(*) FROM sos_events
UNION ALL SELECT 'notification_dispatch_logs', COUNT(*) FROM notification_dispatch_logs
UNION ALL SELECT 'community_safety_observations', COUNT(*) FROM safety_factor_observations WHERE provenance NOT IN ('OSM_PBF_LOCAL', 'OSM_OVERPASS')
UNION ALL SELECT 'preserved_osm_observations', COUNT(*) FROM safety_factor_observations WHERE provenance IN ('OSM_PBF_LOCAL', 'OSM_OVERPASS')
UNION ALL SELECT 'preserved_safety_import_runs', COUNT(*) FROM safety_import_runs
UNION ALL SELECT 'preserved_roles', COUNT(*) FROM roles
UNION ALL SELECT 'preserved_flyway_history', COUNT(*) FROM flyway_schema_history;
SQL

echo
echo "[dev-reset-user-data] Complete."
