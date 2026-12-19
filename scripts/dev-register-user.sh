#!/usr/bin/env bash
set -euo pipefail

# Development-only helper to register and OTP-verify a synthetic test user
# via the existing /api/v1/auth/register and /api/v1/auth/verify-otp endpoints.
# Requires APP_ENV=development and OTP_DEV_EXPOSE=true on the backend.
# Prompts interactively for password (hidden input) and never logs passwords, OTPs, or tokens.

BASE_URL="${API_BASE_URL:-http://localhost:8080/api/v1}"
EMAIL="${1:-}"
PHONE="${2:-}"

if [ -z "$EMAIL" ] || [ -z "$PHONE" ]; then
  echo "Usage: $0 <email> <+91XXXXXXXXXX>" >&2
  exit 1
fi

read -rsp "Enter password for ${EMAIL}: " PASSWORD
echo
if [ -z "$PASSWORD" ]; then
  echo "[dev-register] Password cannot be empty." >&2
  exit 1
fi

REG_PAYLOAD=$(DEV_EMAIL="$EMAIL" DEV_PHONE="$PHONE" DEV_PASS="$PASSWORD" python3 -c '
import json, os
print(json.dumps({
    "fullName": "Dev Test User",
    "email": os.environ["DEV_EMAIL"],
    "mobileNumber": os.environ["DEV_PHONE"],
    "password": os.environ["DEV_PASS"],
    "termsAccepted": True,
}))
')

REG_RESP=$(curl --noproxy '*' -s -X POST "$BASE_URL/auth/register" \
  -H "Content-Type: application/json" \
  -d "$REG_PAYLOAD")

DEV_OTP=$(python3 -c "import json,sys; d=json.loads(sys.stdin.read()); print((d.get('data') or {}).get('devOtp') or '')" <<< "$REG_RESP")
if [ -z "$DEV_OTP" ]; then
  echo "[dev-register] Registration did not return devOtp (ensure APP_ENV=development and OTP_DEV_EXPOSE=true)." >&2
  exit 1
fi

VERIFY_PAYLOAD=$(DEV_PHONE="$PHONE" DEV_OTP="$DEV_OTP" python3 -c '
import json, os
print(json.dumps({
    "destination": os.environ["DEV_PHONE"],
    "otp": os.environ["DEV_OTP"],
    "purpose": "REGISTRATION",
}))
')

VERIFY_CODE=$(curl --noproxy '*' -s -o /dev/null -w "%{http_code}" -X POST "$BASE_URL/auth/verify-otp" \
  -H "Content-Type: application/json" \
  -d "$VERIFY_PAYLOAD")

unset PASSWORD DEV_OTP REG_PAYLOAD VERIFY_PAYLOAD

if [ "$VERIFY_CODE" != "200" ]; then
  echo "[dev-register] OTP verification failed with HTTP $VERIFY_CODE" >&2
  exit 1
fi

echo "[dev-register] Account registered and verified (HTTP 200)."
