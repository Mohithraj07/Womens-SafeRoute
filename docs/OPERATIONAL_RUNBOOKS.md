# SafeRoute Operational Runbooks

## 1. Deployment (Staging / Production Template)
- **Prerequisites**: Docker Compose v2+, external `.env` / secret manager with all required secrets (`JWT_SECRET`, `TOKEN_PEPPER`, `RATE_LIMIT_HMAC_SECRET`, `OTP_HMAC_PEPPER`, `OUTBOX_AES_KEY_BASE64`, `AUDIT_PSEUDONYM_KEY_BASE64`, `AUDIT_KMS_KEY_URI`, `KMS_*`, `SMS_*`, `FENCING_*`, `POSTGRES_*`, `REDIS_PASSWORD`), `COOKIE_SECURE=true`, `SWAGGER_ENABLED=false`, `OTP_DEV_EXPOSE=false`.
- **Command**: `docker compose -f docker-compose.staging.yml up -d --build`
- **Expected**: `backend` readiness probe `/actuator/health/readiness` returns `UP`; `web` `/nginx-health` returns `OK`.

## 2. Configuration Verification
- **Command**: `curl -s http://localhost:8080/actuator/health`
- **Recovery**: If startup fails with `IllegalStateException` from `ProductionConfigurationValidator`, inspect missing/weak env vars without printing secrets and restart.

## 3. Database Backup
- **Command**: `BACKUP_ENCRYPTION_PASSPHRASE=<secret> ./scripts/backup-postgres.sh`
- **Expected**: `.dump.enc` and `.sha256` created in `BACKUP_DIR`; backups older than `BACKUP_RETENTION_DAYS` pruned.

## 4. Database Restore
- **Command**: `BACKUP_ENCRYPTION_PASSPHRASE=<secret> TARGET_DB=saferoute_restore_verify ./scripts/restore-postgres.sh ./backups/postgres/<file>.dump.enc`
- **Expected**: SHA-256 verified, PostGIS enabled, `pg_restore` succeeds, `flyway_schema_history` shows `V1`–`V5` `t`.

## 5. Database Migration
- **Rule**: Incremental Flyway migrations (`V6+`) only; never modify `V1`–`V5`.
- **Command**: Take a verified backup first, then deploy backend (`spring.flyway.enabled=true`). Rollback via `restore-postgres.sh` if migration fails.

## 6. Redis Recovery
- **Command**: `docker compose -f docker-compose.staging.yml restart redis`
- **Expected**: AOF persistence replays active rate-limit/revocation state; production rate limiter fails closed (`503`) while Redis is down.

## 7. SMS Provider Outage
- **Check**: Inspect `HttpSmsGatewayAdapter` logs (masked phone + `idempotencyKey`) and `notification_outbox` `DISPATCH_STATUS_UNKNOWN` rows.
- **Recovery**: Never blindly resend `DISPATCH_STATUS_UNKNOWN` via non-idempotent providers; reconcile via `queryStatus(idempotencyKey)` once provider recovers.

## 8. External KMS Outage
- **Check**: `/actuator/health` `saferouteDependencies.kmsAvailable=false`.
- **Recovery**: Audit re-identification fails closed; restore KMS connectivity/IAM credentials and verify `kmsAvailable=true`.

## 9. GraphHopper Outage
- **Check**: Routing returns HTTP `503 Service Unavailable` (never silently falls back to `dev-mock` in production).
- **Recovery**: Check `graphhopper` container health (`:8989/health`) and `/data/graph-cache`; rebuild via `./scripts/import-india-osm.sh` if corrupted.

## 10. Multi-Node Fencing Failure
- **Check**: `ws_gateway_leases` / `ws_edge_leases` in `UNKNOWN` state; revocation API returns `202 Accepted` (ACK withheld).
- **Recovery**: Verify L4/LB fencing control-plane connectivity, confirm zero active sockets on isolated node, then allow node re-registration with a new `fencing_epoch`.

## 11. WebSocket Revocation Failure
- **Check**: `TrackedRecipientSession` in `UNKNOWN_UNRESOLVED`.
- **Recovery**: Trigger `NetworkFencingController` independent route withdrawal + socket termination; verify `ws_gateway_leases` transitions to `FENCED`.

## 12. Audit Key Rotation
- **Command**: `POST /api/v1/admin/audit/keys/rotate` (Admin JWT + `X-Correlation-Id`).
- **Expected**: Previous key retired (`retired_at` set), new key activated, `KEY_ROTATION` logged in `audit_pseudonym_access_logs`.

## 13. Audit Key Destruction
- **Rule**: Active keys cannot be destroyed (`retire` first). Backups age out per `BACKUP_RETENTION_DAYS` before cryptographic erasure is complete.
- **Command**: `POST /api/v1/admin/audit/keys/{keyId}/destroy` (Admin JWT).

## 14. GPS Retention Failure
- **Check**: `saferoute.gps.purge_failures > 0` or dead-man alert at `26h`.
- **Recovery**: Inspect PostgreSQL lock/ShedLock table (`shedlock`), resolve DB contention, and verify `GpsRetentionService.purgeExpiredLocations()` clears backlog.

## 15. Incident Evidence Hold
- **Command**: `POST /api/v1/journeys/{journeyId}/incident-hold` (owner) or Android `Place SOS Evidence Hold`.
- **Expected**: `incident_evidence_holds` row excludes journey GPS from 24h automatic purge until hold release.

## 16. Service Rollback
- **Command**: Restore DB backup if schema changed, redeploy previous image tag, verify `/actuator/health/readiness`.

## 17. Emergency Shutdown
- **Command**: `docker compose -f docker-compose.staging.yml stop web backend` (preserves PostgreSQL/Redis volumes for forensic/audit integrity).
