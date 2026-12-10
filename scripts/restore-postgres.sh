#!/usr/bin/env bash
set -euo pipefail

# Restore PostgreSQL backup into a target container/database and verify Flyway + schema integrity.
if [ $# -lt 1 ]; then
  echo "Usage: $0 <backup_file.dump|backup_file.dump.enc>" >&2
  exit 1
fi

INPUT_FILE="$1"
CONTAINER_NAME="${POSTGRES_CONTAINER:-womens-saferoute-postgres-1}"
PG_USER="${POSTGRES_USER:-saferoute}"
TARGET_DB="${TARGET_DB:-saferoute_restore_verify}"

if [ ! -f "$INPUT_FILE" ]; then
  echo "[restore] ERROR: Backup file not found: $INPUT_FILE" >&2
  exit 1
fi

WORK_DUMP="$INPUT_FILE"
TMP_DEC=""
cleanup() {
  if [ -n "$TMP_DEC" ] && [ -f "$TMP_DEC" ]; then
    rm -f "$TMP_DEC"
  fi
}
trap cleanup EXIT

if [[ "$INPUT_FILE" == *.enc ]]; then
  if [ -z "${BACKUP_ENCRYPTION_PASSPHRASE:-}" ]; then
    echo "[restore] ERROR: BACKUP_ENCRYPTION_PASSPHRASE is required for encrypted backups" >&2
    exit 1
  fi
  if [ -f "${INPUT_FILE}.sha256" ]; then
    shasum -a 256 -c "${INPUT_FILE}.sha256"
  fi
  TMP_DEC="$(mktemp /tmp/saferoute_restore_XXXXXX.dump)"
  openssl enc -d -aes-256-cbc -pbkdf2 -in "$INPUT_FILE" -out "$TMP_DEC" -pass env:BACKUP_ENCRYPTION_PASSPHRASE
  WORK_DUMP="$TMP_DEC"
elif [ -f "${INPUT_FILE}.sha256" ]; then
  shasum -a 256 -c "${INPUT_FILE}.sha256"
fi

echo "[restore] Recreating clean verification database: $TARGET_DB"
docker exec "$CONTAINER_NAME" psql -U "$PG_USER" -d postgres -c "DROP DATABASE IF EXISTS \"$TARGET_DB\";"
docker exec "$CONTAINER_NAME" psql -U "$PG_USER" -d postgres -c "CREATE DATABASE \"$TARGET_DB\";"
docker exec "$CONTAINER_NAME" psql -U "$PG_USER" -d "$TARGET_DB" -c "CREATE EXTENSION IF NOT EXISTS postgis; CREATE EXTENSION IF NOT EXISTS \"uuid-ossp\";"

echo "[restore] Running pg_restore into $TARGET_DB"
cat "$WORK_DUMP" | docker exec -i "$CONTAINER_NAME" pg_restore -U "$PG_USER" -d "$TARGET_DB" --no-owner --no-acl

echo "[restore] Verifying Flyway history and table counts in $TARGET_DB"
docker exec "$CONTAINER_NAME" psql -U "$PG_USER" -d "$TARGET_DB" -c "SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank;"
docker exec "$CONTAINER_NAME" psql -U "$PG_USER" -d "$TARGET_DB" -c "SELECT (SELECT count(*) FROM users) AS users_count, (SELECT count(*) FROM journeys) AS journeys_count;"
echo "[restore] Verification completed successfully."
