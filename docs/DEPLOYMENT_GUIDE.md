# Deployment Guide

## 1. Local Development
1. Copy `.env.example` to `.env` and keep `APP_ENV=development` for local mock adapters (`SMS_PROVIDER=dev-mock`, `KMS_PROVIDER=local`, `ROUTING_PROVIDER=dev-mock`, `FENCING_DRIVER=local`).
2. Start PostgreSQL/PostGIS and Redis: `docker compose up -d postgres redis`.
3. Start Backend (`cd backend && mvn spring-boot:run`) and Web (`cd web && npm run dev`).

## 2. Staging / Production Template (`docker-compose.staging.yml`)
Production/staging startup (`APP_ENV=production`) **fails closed** unless all external dependencies and strong (>=32-byte) secrets are injected via environment variables / secret manager:
- **Database**: `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `DB_USERNAME`, `DB_PASSWORD`, and least-privilege role from [staging-roles.sql](file:///Users/mohithrajs/Documents/My%20Projects/Womens-SafeRoute/infrastructure/postgres/staging-roles.sql).
- **Redis**: `REDIS_PASSWORD` (with `noeviction` + AOF in [redis-staging.conf](file:///Users/mohithrajs/Documents/My%20Projects/Womens-SafeRoute/infrastructure/redis/redis-staging.conf)) and `REDIS_SSL_ENABLED=true` for remote TLS.
- **SMS / India TRAI DLT**: `SMS_PROVIDER=http`, `SMS_API_URL`, `SMS_STATUS_URL_BASE`, `SMS_AUTH_TOKEN`, `SMS_SENDER_ID`, `SMS_DLT_ENTITY_ID`, `SMS_DLT_TEMPLATE_ID`.
- **External KMS**: `KMS_PROVIDER=http`, `KMS_BASE_URL`, `KMS_AUTH_TOKEN`, `AUDIT_KMS_KEY_URI`.
- **GraphHopper + Indian OSM**: `ROUTING_PROVIDER=graphhopper`, `GRAPHHOPPER_BASE_URL=http://graphhopper:8989`. Acquire & build graph data first via `./scripts/import-india-osm.sh`.
- **Multi-Node Fencing**: `FENCING_DRIVER=http`, `FENCING_CONTROL_PLANE_URL`, `FENCING_AUTH_TOKEN`, `FENCING_PEER_ACK_SECRET`.
- **Security**: `COOKIE_SECURE=true`, `SWAGGER_ENABLED=false`, `OTP_DEV_EXPOSE=false`, `CORS_ALLOWED_ORIGINS`, `TRUSTED_PROXIES`.

See [OPERATIONAL_RUNBOOKS.md](file:///Users/mohithrajs/Documents/My%20Projects/Womens-SafeRoute/docs/OPERATIONAL_RUNBOOKS.md), [DPDP_PRIVACY_READINESS.md](file:///Users/mohithrajs/Documents/My%20Projects/Womens-SafeRoute/docs/DPDP_PRIVACY_READINESS.md), and [ANDROID_PHYSICAL_GPS_PROCEDURE.md](file:///Users/mohithrajs/Documents/My%20Projects/Womens-SafeRoute/docs/ANDROID_PHYSICAL_GPS_PROCEDURE.md).
