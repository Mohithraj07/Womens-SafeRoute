#!/usr/bin/env bash
set -euo pipefail

# Development-only interactive admin provisioning script.
# Strictly refuses to run outside APP_ENV=development.
# Prompts interactively for password (hidden input) and never logs or persists plaintext passwords.

APP_ENV_VAL="${APP_ENV:-development}"
if [ "$APP_ENV_VAL" != "development" ]; then
  echo "[dev-create-admin] REFUSED: Admin bootstrap is allowed only when APP_ENV=development (got '$APP_ENV_VAL')." >&2
  exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
JAR_PATH="$REPO_ROOT/backend/target/womens-saferoute-backend-0.1.0-SNAPSHOT.jar"

if [ ! -f "$JAR_PATH" ]; then
  echo "[dev-create-admin] Backend JAR not found; building..."
  (cd "$REPO_ROOT/backend" && mvn package -DskipTests -B)
fi

DB_URL="${DB_URL:-jdbc:postgresql://localhost:5434/saferoute}" \
DB_USERNAME="${DB_USERNAME:-saferoute}" \
DB_PASSWORD="${DB_PASSWORD:-saferoute_dev_password}" \
REDIS_HOST="${REDIS_HOST:-localhost}" \
REDIS_PORT="${REDIS_PORT:-6380}" \
APP_ENV="development" \
java -jar "$JAR_PATH" \
  --spring.profiles.active=dev-admin-bootstrap \
  --spring.main.web-application-type=none \
  --spring.task.scheduling.enabled=false
