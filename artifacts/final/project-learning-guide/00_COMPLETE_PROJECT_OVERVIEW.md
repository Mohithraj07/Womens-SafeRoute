# 00 — Complete Project Overview: Women's SafeRoute and Emergency Contact Network

Welcome to the **Women's SafeRoute and Emergency Contact Network** learning guide. This document series teaches you how the entire full-stack system is organized, why each file exists, and how the **React website**, **native Java Android app**, **Java 21 Spring Boot backend**, **PostgreSQL/PostGIS database**, **Redis cache**, and **GraphHopper routing engine** work together as one cohesive application.

> **Important Note on Scope & Secrets:** All explanations in this guide are derived directly from the actual source code in `/Users/mohithrajs/Documents/My Projects/Womens-SafeRoute`. No secrets, passwords, API keys, or private tokens are included. Planned/external production adapters (live SMS DLT, SMTP email, FCM push, and official 112 dispatch) are clearly distinguished from locally implemented and verified features.

---

## 1. Big Picture: What Does Women's SafeRoute Do?

Conventional navigation apps (like Google Maps) pick routes mainly by **shortest distance** or **fastest travel time**, while standalone panic apps only offer a basic **SOS button** with no route awareness. **Women's SafeRoute** combines five capabilities into one platform:

1. **Safety-Aware Route Planning:** Uses a self-hosted **GraphHopper** routing engine over Southern India OpenStreetMap (OSM) data to generate candidate walking/driving routes, then ranks them using **45% Safety + 35% Time + 20% Distance**.
2. **Moderated Safety Intelligence:** Collects safety observations (lighting, CCTV, police stations, hospitals, public activity, and hazards) from community submissions and a local OSM `.osm.pbf` importer. New observations always enter as `PENDING` and **only `APPROVED`, unexpired observations** affect route scores. Missing data never implies safety—it defaults to a neutral `50.0` baseline with `0.0` confidence and explicit warnings.
3. **Emergency Contacts & Explicit Consent:** Users register up to **10 active emergency contacts**, verify each contact's phone via 6-digit OTP, and send consent invitations for live location sharing. Revoking consent immediately terminates recipient access.
4. **Live Journey Monitoring & Deviation Detection:** While a journey is `ACTIVE`, the Android foreground service (or browser `watchPosition`) streams GPS coordinates. `RouteDeviationDetector` filters out inaccurate (`> 50 m`) or stale (`> 60 s`) readings and triggers a deviation alert after **3 consecutive readings > 75 m** off-route (resetting at `<= 65 m` hysteresis).
5. **Durable SOS & Evidence Holds:** Activating SOS places a **90-day incident evidence hold** on the active journey's GPS history (preventing automatic 24-hour GPS purging), dispatches idempotent notifications across SMS/Email/Push adapters with retry scheduling, and displays Indian emergency helplines (`112`, `181`, `1091`, `108`) without falsely claiming automated government dispatch.

---

## 2. Complete Project Directory Structure

Across the repository, there are **436 relevant source, configuration, migration, script, documentation, and test files** (excluding generated build outputs and third-party dependencies).

```text
Womens-SafeRoute/
├── .env.example                          # Template of required environment variables (no secrets)
├── .gitignore                            # Excludes .env, keys, build outputs, node_modules, PBF binaries
├── README.md                             # Project introduction and quickstart commands
├── docker-compose.yml                    # Local dev stack: PostGIS, Redis, GraphHopper, Backend, Web
├── docker-compose.staging.yml            # Hardened staging/production Docker Compose template
├── docker-compose.yml.*.bak              # Historical Compose snapshots kept before GraphHopper/backend additions
│
├── backend/                              # Java 21 + Spring Boot 3.4.3 modular monolith (261 files)
│   ├── Dockerfile                        # Multi-stage Maven build -> Temurin 21 JRE image
│   ├── pom.xml                           # Maven dependencies (Spring Boot, PostGIS, Redis, JJWT, ShedLock)
│   └── src/
│       ├── main/java/com/saferoute/      # 219 Java source files across 14 domain packages
│       │   ├── SafeRouteApplication.java # Spring Boot entry point
│       │   ├── audit/                    # Pseudonymization, KMS envelope encryption, hash-chained audit logs (11)
│       │   ├── auth/                     # Registration, OTP, JWT, refresh rotation, RBAC, dev admin CLIs (40)
│       │   ├── common/                   # SecurityConfig, CORS, ShedLock, OpenAPI, exceptions, health (18)
│       │   ├── contacts/                 # Emergency contacts CRUD, +91/E.164, OTP verify, consent invites (28)
│       │   ├── geocoding/                # Nominatim proxy controller + Redis Lua global throttle (3)
│       │   ├── incidents/                # 90-day SOS/incident evidence holds (2)
│       │   ├── journeys/                 # Journey planning/tracking, off-route deviation detector (10)
│       │   ├── location/                 # GPS updates, live shares, recipient JWT/WS tickets, multi-node fencing (30)
│       │   ├── notifications/            # Transactional OTP outbox, SMS adapters, HMAC/AES-GCM crypto (12)
│       │   ├── routing/                  # GraphHopper HTTP adapter, dev mock adapter, RoutingService (8)
│       │   ├── safety/                   # SafetyScoreCalculator, moderation, Overpass & Local OSM PBF importer (19)
│       │   ├── sos/                      # SOS activation/cancel/retry, email/push adapters, Indian helplines (25)
│       │   └── users/                    # Profile viewing/updating and active device session management (12)
│       ├── main/resources/
│       │   ├── application.yml           # Spring Boot, HikariCP, Redis, JWT, GraphHopper, DPDP settings
│       │   └── db/migration/             # Flyway SQL migrations V1 through V7 (7 files)
│       └── test/                         # 33 Java unit & Testcontainers integration tests + 1 test properties
│
├── web/                                  # React 19 + TypeScript + Vite + Tailwind v4 website (49 files)
│   ├── Dockerfile                        # Multi-stage Node 22 build -> Nginx 1.27 SPA server
│   ├── nginx.conf                        # SPA fallback, /api/ & /ws/ reverse proxy, security headers
│   ├── package.json / package-lock.json  # NPM dependencies (React Router, Zustand, Axios, MapLibre GL)
│   ├── tsconfig.json / vite.config.ts    # TypeScript strict config & Vite :5173 dev proxy
│   ├── index.html                        # Root HTML page mounting /src/main.tsx
│   └── src/
│       ├── main.tsx / App.tsx / index.css# React entry point, router table, Tailwind v4 theme tokens
│       ├── config/mapConfig.ts           # OpenFreeMap vector tile configuration
│       ├── pages/                        # 17 full-page screens (Auth, Dashboard, Journey, SOS, Safety, Recipient)
│       ├── components/                   # AppShell, ProtectedRoute, SafeRouteMap (3)
│       ├── services/                     # Axios HTTP clients + TypeScript DTOs (api, geocoding, journeys, safety, sos) (5)
│       ├── store/                        # Zustand state stores (useAppStore, useAuthStore) (2)
│       ├── utils/                        # Geolocation acquisition, contact validation, safety confidence (3)
│       └── __tests__/                    # 5 Vitest unit/service test suites
│
├── android/                              # Native Java Android mobile app (73 files)
│   ├── build.gradle / settings.gradle    # Root Gradle build configuration (AGP 8.7.3)
│   ├── gradle.properties / gradlew*      # JVM settings & Gradle 8.10.2 wrapper
│   └── app/
│       ├── build.gradle / proguard-rules # Android SDK 35 (min 26), MapLibre, Retrofit, Security Crypto
│       └── src/
│           ├── main/AndroidManifest.xml  # Permissions (Location, Foreground Service, Notifications) & 16 Activities
│           ├── main/java/com/saferoute/mobile/
│           │   ├── MainActivity.java     # Public landing screen with backend health & 112 dial
│           │   ├── auth/                 # EncryptedTokenStore (Android Keystore), AuthValidator (3)
│           │   ├── contacts/             # ContactValidator (1)
│           │   ├── network/              # ApiClient (401 synchronized refresh), Retrofit APIs & Models (12)
│           │   ├── service/              # JourneyTrackingForegroundService (GPS streaming & deviation alerts) (1)
│           │   └── ui/                   # 15 Activities + LocationValidationHelper + SafetyConfidenceHelper (18)
│           ├── main/res/                 # 17 XML layouts + colors, strings, themes (20)
│           └── test/java/com/saferoute/mobile/ # 8 JUnit + OkHttp MockWebServer unit tests
│
├── infrastructure/                       # Supporting server & monitoring configs
│   ├── graphhopper/config.yml            # GraphHopper 11 config (foot & car profiles, encoded values)
│   ├── monitoring/                       # Prometheus scrape config & Stall/Down alert rules
│   ├── postgres/                         # PostGIS extension init & staging least-privilege SQL role
│   └── redis/                            # Hardened staging Redis config (AOF, no FLUSHALL)
│
├── scripts/                              # 9 DevOps & development helper scripts
│   ├── start-dev.sh / stop-dev.sh        # Start/stop PostgreSQL and Redis Docker containers
│   ├── backup-postgres.sh / restore-postgres.sh # Encrypted pg_dump & verified pg_restore
│   ├── dev-create-admin.sh / dev-promote-admin.sh # Interactive dev-only admin CLI wrappers
│   ├── dev-register-user.sh / dev-reset-user-data.sh # Dev test user creation & safe user-data reset
│   └── import-india-osm.sh               # Downloads Geofabrik Southern India PBF & builds GraphHopper cache
│
└── docs/                                 # 16 architecture, API, DPDP privacy, runbook & user guides
```

### Excluded Directories (Why They Are Not Source Code)
| Directory / Pattern | Why Excluded |
|---|---|
| `node_modules/` | Downloaded third-party NPM packages for `web/`; rebuilt anytime from `package-lock.json`. |
| `backend/target/` | Maven compiled `.class` files, Surefire test XMLs, and packaged `.jar`; rebuilt via `mvn clean package`. |
| `android/app/build/` & `android/.gradle/` | Gradle compiled APKs, R-classes, and caches; rebuilt via `./gradlew assembleDebug`. |
| `infrastructure/graphhopper/data/` & `*.osm.pbf` | Large binary OpenStreetMap extract (~535 MB) and pre-built GraphHopper routing graph cache. |
| `backups/` & `artifacts/` | Database dump archives and generated QA/acceptance/report outputs (including this learning guide). |
| `.git/` | Git version-control object database. |

---

## 3. Folder-by-Folder Responsibility Summary

| Folder | File Types | Responsibility | Used By |
|---|---|---|---|
| `backend/src/main/java/com/saferoute/auth` | Java | Registration, OTPs, JWT minting/validation, refresh rotation, dev admin CLIs | Web, Android, all protected APIs |
| `backend/src/main/java/com/saferoute/users` | Java | User profile CRUD and active device session listing/revocation | Web (`ProfilePage`, `SessionsPage`), Android |
| `backend/src/main/java/com/saferoute/contacts` | Java | Emergency contacts (max 10), +91/E.164 normalization, OTP verify, consent invites | Web (`ContactsPage`), Android, `sos`, `location` |
| `backend/src/main/java/com/saferoute/geocoding` | Java | Proxies Nominatim `/search` & `/reverse` behind a 1,050 ms Redis Lua throttle | Web (`JourneyPage`), Android (`JourneyActivity`) |
| `backend/src/main/java/com/saferoute/routing` | Java | Calls GraphHopper (or dev-mock), maps safety observations to segments, ranks routes | `journeys`, Web, Android |
| `backend/src/main/java/com/saferoute/safety` | Java | `SafetyScoreCalculator` (45/35/20), community moderation, Overpass & Local PBF importer | `routing`, Web (`SafetyObservationsPage`) |
| `backend/src/main/java/com/saferoute/journeys` | Java | Journey lifecycle (`PLANNED -> ACTIVE -> COMPLETED/CANCELLED`), GPS ingest, deviation | Web (`JourneyPage`, `JourneyHistoryPage`), Android |
| `backend/src/main/java/com/saferoute/incidents` | Java | 90-day incident/SOS evidence holds blocking raw GPS deletion | `journeys`, `sos`, `GpsRetentionService` |
| `backend/src/main/java/com/saferoute/location` | Java | Live location shares, recipient JWT/WS tickets, multi-node fencing, 24h GPS purge | Web (`RecipientSharePage`), `journeys` |
| `backend/src/main/java/com/saferoute/notifications` | Java | Crash-safe transactional outbox, HMAC/AES-GCM crypto, SMS gateway adapters | `auth`, `contacts`, `location`, `sos` |
| `backend/src/main/java/com/saferoute/sos` | Java | SOS activation/cancel/resolve/retry, Email/Push adapters, Indian 112 helplines | Web (`SosPage`, `NotificationsPage`), Android (`SosActivity`) |
| `backend/src/main/java/com/saferoute/audit` | Java | Hash-chained recipient access audit logs, KMS envelope encryption, re-identification | `location`, `journeys`, Admin audit APIs |
| `backend/src/main/java/com/saferoute/common` | Java | Spring Security, CORS, ShedLock, `BaseEntity`, `GlobalExceptionHandler`, Actuator health | All backend modules |
| `backend/src/main/resources/db/migration` | SQL | Flyway `V1`–`V7` schema definitions (PostgreSQL + PostGIS spatial indexes) | Backend startup / PostgreSQL |
| `web/src/` | TS/TSX/CSS | React 19 UI, Zustand auth/app stores, Axios interceptors, MapLibre map, Vitest tests | End-user & Admin web browsers |
| `android/app/src/main/` | Java/XML | Native Android UI (16 Activities), Keystore JWT storage, Foreground GPS service, MapLibre | Android smartphones / emulator |

---

## 4. How the Complete System Works Together

```text
  [ React + TS Web (:5173 / Nginx :80) ]       [ Native Java Android App (10.0.2.2:8080) ]
                     \                                       /
                      \---- HTTPS REST (/api/v1/*) + WS ----/
                                         |
                                         v
                   [ Java 21 Spring Boot Backend (:8080) ]
                     /          |            |          \
                    v           v            v           v
           [ PostgreSQL 16   [ Redis 7    [ GraphHopper  [ External Adapters:
             + PostGIS 3.4 ]   Cache &      Engine       Nominatim, Overpass,
             (Flyway V1-V7)    Lua Lock ]   (:8989) ]    SMS / Email / FCM / KMS ]
```

**Core Design Principles:**
- **Layered Backend:** Every feature flows cleanly through `Controller` (HTTP/validation/rate limit) → `Service` (business rules/transactions) → `Repository` (JPA/SQL) → `PostgreSQL/PostGIS`.
- **Client Separation:** Neither the Website nor the Android app talks directly to PostgreSQL, Redis, GraphHopper, or Nominatim. All spatial, security, and third-party calls pass through the Spring Boot backend.
- **Fail-Closed Security & Safety:** If Redis is down during Nominatim geocoding or production rate limiting, the backend fails closed (`503`) rather than bypassing upstream limits. If safety data is missing or `PENDING`, routes default to neutral `50.0` with explicit warnings.

**Next:** Read [01_BACKEND_FILE_BY_FILE.md](file:///Users/mohithrajs/Documents/My%20Projects/Womens-SafeRoute/artifacts/final/project-learning-guide/01_BACKEND_FILE_BY_FILE.md) to examine every single Java backend file.
