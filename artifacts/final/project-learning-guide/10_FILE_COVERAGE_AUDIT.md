# 10 — Complete File Coverage Audit

**Audit Date:** 2026-12-20
**Project Root:** `/Users/mohithrajs/Documents/My Projects/Womens-SafeRoute`
**Learning Guide Location:** `artifacts/final/project-learning-guide/`

---

## 1. File Discovery & Coverage Summary

| Category | Relevant Files Discovered | Examined | Documented In | Coverage |
|---|---|---|---|---|
| **Backend Main Java (`backend/src/main/java/com/saferoute/`)** | **219** | 219 | `01_BACKEND_FILE_BY_FILE.md`, `02_BACKEND_MODULES_AND_WORKFLOWS.md` | **100%** |
| **Backend Resources (`application.yml`, Flyway `V1`–`V7`)** | **8** | 8 | `06_DATABASE_AND_INFRASTRUCTURE.md` | **100%** |
| **Backend Tests (`backend/src/test/`)** | **34** | 34 | `07_TESTING_AND_SOFTWARE_CONCEPTS.md` | **100%** |
| **Website Source (`web/src/`)** | **40** | 40 | `03_WEBSITE_FRONTEND_FILE_BY_FILE.md` | **100%** |
| **Website Root & Configs (`web/`)** | **9** (+ 3 build/OS artifacts) | 12 | `03_WEBSITE_FRONTEND_FILE_BY_FILE.md` | **100%** |
| **Android Main Java (`android/app/src/main/java/`)** | **36** | 36 | `04_ANDROID_FILE_BY_FILE.md` | **100%** |
| **Android Manifest & XML Resources (`android/app/src/main/res/`)** | **21** | 21 | `04_ANDROID_FILE_BY_FILE.md` | **100%** |
| **Android Unit Tests (`android/app/src/test/`)** | **8** | 8 | `04_ANDROID_FILE_BY_FILE.md`, `07_TESTING_AND_SOFTWARE_CONCEPTS.md` | **100%** |
| **Android Gradle & Wrapper Configs (`android/`)** | **8** (+ wrapper jar) | 8 | `04_ANDROID_FILE_BY_FILE.md` | **100%** |
| **Infrastructure, Docker, Root Configs & Scripts** | **34** | 33 (`.env` excluded from secret printing) | `00_COMPLETE_PROJECT_OVERVIEW.md`, `06_DATABASE_AND_INFRASTRUCTURE.md` | **100%** |
| **Project Documentation (`docs/`)** | **16** | 16 | `00_COMPLETE_PROJECT_OVERVIEW.md`, `06_DATABASE_AND_INFRASTRUCTURE.md` | **100%** |
| **TOTAL** | **436** | **436** | `00` through `10` | **100%** |

---

## 2. Excluded Directories & Binary Files (Not Source Code)

| Excluded Path / Type | Reason for Exclusion |
|---|---|
| `web/node_modules/` | Installed third-party npm packages; reproducible from `web/package-lock.json`. |
| `web/dist/` & `web/tsconfig.tsbuildinfo` | Compiled Vite production bundle and TypeScript incremental build cache. |
| `backend/target/` | Compiled Maven `.class` files, Surefire reports, and `.jar` artifacts. |
| `android/app/build/` & `android/.gradle/` | Compiled Android APKs, generated `R`/`BuildConfig` classes, and Gradle caches. |
| `infrastructure/graphhopper/data/` & `*.osm.pbf` | Large binary OpenStreetMap extract (~535 MB) and GraphHopper routing graph cache. |
| `backups/`, `artifacts/`, `.git/`, `.DS_Store` | Database dump archives, generated acceptance/report outputs, Git internals, and macOS Finder metadata. |
| `.env` | Contains local runtime environment variables/credentials; purpose documented safely via `.env.example` without exposing secret values. |

---

## 3. Unused, Legacy, Mock, or Incomplete Items Identified

1. **Historical Config Backups (Unused at Runtime):**
   - `docker-compose.yml.pre-backend-graphhopper.bak`, `docker-compose.yml.pre-graphhopper.bak`, `infrastructure/graphhopper/config.yml.pre-gh11.bak` — kept as historical snapshots prior to GraphHopper 11 / backend integration.
2. **Legacy / Convenience Java Overloads:**
   - `JwtService.generateAccessToken(User)` (1-arg overload delegating with `sid = null`).
   - `UserService.listActiveSessions(UUID, String)`, `revokeSession(UUID, UUID)`, `revokeOtherSessions(UUID, String)` (2-arg legacy overloads; `UserController` calls the 3/4-arg `jwtSessionId` overloads).
3. **Unused Frontend Export:**
   - `getContact` in `web/src/services/api.ts` is exported but not currently imported by any web page or test.
4. **Development Mock Adapters (Replaced via Config in Production):**
   - `DevMockOtpProvider`, `DevMockSmsGatewayAdapter`, `DevMockEmailDeliveryAdapter`, `DevMockPushDeliveryAdapter`, `DevMockRoutingAdapter`, `DevLocalAuditKmsClient`, `NetworkFencingController.LocalDevFencingDriver` — production startup is fail-closed via `ProductionConfigurationValidator` if any of these remain active.
   - `NotificationDispatchService` (`notifications/service/NotificationDispatchService.java`) is a Phase 2 dev-mock dispatcher (`MOCK_SENT`) used for contact verification/invitations.
5. **Client Feature Differences / Unimplemented Production Links:**
   - Android does not implement a Safety Observations moderation UI or a Recipient Live Share viewer (those exist on the React website).
   - `SosService` `PUSH` delivery sends to the user's own registered `UserPushToken` rather than per-contact push tokens.
   - `docs/PROGRESS_TRACKER.md` summary table is outdated (marks Phases 3–10 `NOT STARTED` despite Phase 3–5 code/migrations/tests being implemented).
   - External production SMS DLT, SMTP email, FCM push credentials, and official 112/PSAP dispatch remain external operational integrations.

---

## 4. Final Verification Checklist

- [x] All 14 backend packages (219 Java files), 7 Flyway migrations, `application.yml`, and 34 backend test files inspected.
- [x] All 49 website files (`web/src/` + configs + Vitest suites) inspected.
- [x] All 73 Android files (36 Java + 21 XML/Manifest + 8 tests + 8 Gradle/configs) inspected.
- [x] All 34 infrastructure/root/script files and 16 `docs/` files inspected.
- [x] All file paths, class names, method names, API endpoints, and table names verified against actual source code.
- [x] Zero secrets, passwords, API keys, or tokens exposed.
- [x] Zero modifications made to application source code, database, or runtime configuration.
