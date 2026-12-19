# Women's SafeRoute — Admin & Operations Guide

## 1. Safety Observation Moderation (`ADMIN` / `MODERATOR`)
- Navigate to **Safety** (`/safety`) in the web dashboard when signed in with an `ADMIN` or `MODERATOR` account.
- Review the **Pending Moderation Queue** (`GET /api/v1/safety/observations/pending`).
- Inspect provenance (`COMMUNITY_SUBMISSION`, `OSM_OVERPASS`, etc.), factor scores, and evidence notes/URLs, then **Approve** or **Reject** (`POST /api/v1/safety/observations/{id}/review`).
- Only `APPROVED` observations with `expiresAt > now` influence `RoutingService` route scoring.

## 2. OpenStreetMap Overpass Ingestion (`ADMIN`)
- Use `POST /api/v1/safety/observations/ingest/osm` (or the Admin UI on `/safety`) with a bounding box `<= 0.05° × 0.05°` to import real `highway=street_lamp`, `amenity=police`, `amenity=hospital`, and `man_made=surveillance` features from the free Overpass API.
- Imported observations enter as `PENDING` with `provenance = "OSM_OVERPASS"` until reviewed, and never fabricate data if Overpass is unreachable.

## 3. Production Deployment & Backups
- Use `docker-compose.staging.yml` with TLS termination, externalized secrets (`POSTGRES_PASSWORD`, `REDIS_PASSWORD`, `JWT_SECRET`, `OTP_CRYPTO_KEY`), and internal-only DB/Redis/GraphHopper networks.
- Run `./scripts/backup-postgres.sh` on a schedule and verify recovery with `./scripts/restore-postgres.sh`.
- Monitor `/actuator/health`, Prometheus (`infrastructure/monitoring/prometheus.yml`), and alert rules (`infrastructure/monitoring/alert-rules.yml`).
