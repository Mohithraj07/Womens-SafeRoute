#!/usr/bin/env bash
set -euo pipefail

# Encrypted PostgreSQL backup script with SHA-256 verification and retention pruning.
BACKUP_DIR="${BACKUP_DIR:-./backups/postgres}"
RETENTION_DAYS="${BACKUP_RETENTION_DAYS:-14}"
CONTAINER_NAME="${POSTGRES_CONTAINER:-womens-saferoute-postgres-1}"
PG_USER="${POSTGRES_USER:-saferoute}"
PG_DB="${POSTGRES_DB:-saferoute}"
TIMESTAMP="$(date -u +%Y%m%dT%H%M%SZ)"

mkdir -p "$BACKUP_DIR"
RAW_FILE="$BACKUP_DIR/${PG_DB}_${TIMESTAMP}.dump"
ENC_FILE="${RAW_FILE}.enc"
SHA_FILE="${RAW_FILE}.sha256"

echo "[backup] Starting pg_dump for db=$PG_DB container=$CONTAINER_NAME"
docker exec "$CONTAINER_NAME" pg_dump -U "$PG_USER" -d "$PG_DB" -Fc > "$RAW_FILE"

if [ ! -s "$RAW_FILE" ]; then
  echo "[backup] ERROR: Backup file is empty" >&2
  rm -f "$RAW_FILE"
  exit 1
fi

if [ -n "${BACKUP_ENCRYPTION_PASSPHRASE:-}" ]; then
  openssl enc -aes-256-cbc -pbkdf2 -salt -in "$RAW_FILE" -out "$ENC_FILE" -pass env:BACKUP_ENCRYPTION_PASSPHRASE
  rm -f "$RAW_FILE"
  shasum -a 256 "$ENC_FILE" > "${ENC_FILE}.sha256"
  echo "[backup] Encrypted backup written: $ENC_FILE"
else
  shasum -a 256 "$RAW_FILE" > "$SHA_FILE"
  echo "[backup] Unencrypted dev/staging backup written: $RAW_FILE (set BACKUP_ENCRYPTION_PASSPHRASE for AES-256 encryption)"
fi

# Prune expired backups
find "$BACKUP_DIR" -type f \( -name "*.dump*" \) -mtime "+$RETENTION_DAYS" -delete
echo "[backup] Completed successfully."
