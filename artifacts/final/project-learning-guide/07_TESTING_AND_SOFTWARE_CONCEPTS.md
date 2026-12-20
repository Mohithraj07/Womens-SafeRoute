# 07 — Testing Suite and Core Software Engineering Concepts

This guide explains how **Women's SafeRoute** is tested across Backend, Website, and Android (**46 test files**), followed by clear explanations of the software engineering concepts used throughout the codebase.

---

## 1. Types of Tests in Women's SafeRoute

| Test Type | What It Checks | Real Project Example |
|---|---|---|
| **Unit Test** | One class or pure function in isolation (fast, mocked dependencies). | `SafetyScoreCalculatorTest.java`, `RouteDeviationDetectorTest.java`, `geolocation.test.ts` |
| **WebMvc / Controller Security Test** | HTTP routing, validation, auth (`401`/`403`), and rate limits with mocked services. | `GeocodingControllerSecurityTest.java`, `SafetyObservationControllerSecurityTest.java` |
| **Embedded HTTP Adapter Test** | Real HTTP client logic against a local `HttpServer` or `MockWebServer`. | `NominatimGeocodingServiceTest.java`, `HttpSmsGatewayAdapterTest.java`, `TokenRefreshTest.java` |
| **Integration Test (Testcontainers)** | Full Spring Boot + real PostgreSQL/PostGIS or Redis containers + Flyway migrations. | `AuthIntegrationTest.java`, `Phase3IntegrationTest.java`, `NominatimGlobalThrottleIntegrationTest.java` |
| **Acceptance / E2E Test** | Real browser (Chrome) and Android emulator (`emulator-5554`) UI + live backend/GraphHopper. | Verified via QA runs documented in `artifacts/` |

---

## 2. Backend Test Files (`backend/src/test/` — 33 Java + 1 properties)

`backend/src/test/resources/application.properties` disables background scheduling (`saferoute.scheduling.enabled=false`) and sets test Redis port `6399`.

### Unit, WebMvc & Embedded HTTP Tests (23 files)
- **Auth & Security:** `AuthServiceTest` (duplicate email 409, unverified login 403), `DevAdminBootstrapRunnerTest`, `DevAdminPromoteRunnerTest`, `InputNormalizerAndPasswordPolicyTest`, `OtpServiceTest` (issue/verify/expiry/max attempts), `RefreshTokenServiceTest` (rotation & family reuse revocation), `HealthControllerTest` (`@WebMvcTest`), `ProductionConfigurationHardeningTest` (prod validator blocks dev secrets/mocks), `UserServiceTest` (profile update & IDOR 404).
- **Contacts:** `ContactVerificationAndInvitationTest` (cooldown 429, expiry, consent accept/revoke), `EmergencyContactServiceTest` (10-contact cap, self-phone block, priority reorder, DND never suppresses SOS), `PhoneNumberNormalizerTest`.
- **Geocoding, Routing & Safety:** `GeocodingControllerSecurityTest` (401, 30/min 429, 503), `NominatimGeocodingServiceTest` (User-Agent, cache, bounds, Redis fail-closed, no query logging), `SafetyObservationControllerSecurityTest` (`ROLE_USER` 403 vs `ROLE_ADMIN` 201/202), `SafetyObservationServiceTest` (Overpass failover, cooldown, PENDING non-influence), `SafetyScoreCalculatorTest` (50.0 neutral baseline, hazard exclusion), `LocalOsmPbfSafetyImporterTest` (synthetic `.osm.pbf` node/dense-node/way centroids, deduplication, resume).
- **Journeys, Location & SOS:** `RouteDeviationDetectorTest` (3 readings >75m, 65m hysteresis, noisy/stale filtering), `TrackedRecipientSessionTest` (epoch checks, idempotent write completion), `HttpSmsGatewayAdapterTest` (DLT payload, `Idempotency-Key`, ambiguous timeout), `HttpExternalAuditKmsClientTest` (wrap/unwrap/rotate/revoke/403/timeout), `SosServiceAndControllerTest` (90d evidence hold, DND override, idempotency, retries, Indian helplines).

### Testcontainers Integration Tests (10 files)
- `AuthIntegrationTest`: Full register -> OTP -> login -> profile -> sessions -> refresh rotation -> reuse revocation -> password reset.
- `SwaggerProductionSecurityTest`: Verifies Swagger is open in `development` and returns `401` in `production`.
- `ContactIntegrationAndConcurrencyTest`: Multi-threaded concurrency tests (5-thread OTP confirm, 2-thread duplicate create) proving pessimistic locks prevent race conditions.
- `V3MigrationTest`: Verifies Flyway V1–V3 constraints directly on PostgreSQL.
- `NominatimGlobalThrottleIntegrationTest`: Uses `redis:7-alpine` to prove two separate `NominatimGeocodingService` instances still obey the 1,050 ms global upstream interval.
- `MultiNodeFencingIntegrationTest`: Tests 2-node gateway leases, stale epoch ACK rejection, and fail-closed `UNKNOWN` on control-plane 500.
- `Phase3IntegrationTest` & `Phase3RemediationTest`: Full end-to-end Phase 3 lifecycle (GraphHopper GeoJSON, recipient outbox AES-GCM zeroization, JWT audience isolation, WS ticket single-use replay rejection, audit key destruction, proxy IP spoofing).
- `GraphHopperRoutingIntegrationTest`: Tests `GraphHopperRoutingAdapter` and `503` when GraphHopper is unreachable.
- `WebSessionRegressionTest`: Tests `HttpOnly` refresh cookie + XSRF, multi-session `current=true`, and self-revocation `400`.

---

## 3. Website & Android Tests (13 files)

- **Web (`web/src/__tests__/` — 5 Vitest files):** `auth.test.ts`, `contacts.test.ts`, `geolocation.test.ts`, `journeys.test.ts`, `safetyAndSos.test.ts` — verify form validators, Zustand `useAuthStore`, GPS accuracy/staleness rejection, `describeSafetyConfidence()`, WebSocket message state updates, and `apiClient` endpoint paths.
- **Android (`android/app/src/test/` — 8 JUnit files):** `AuthValidatorTest`, `ContactValidatorTest`, `LocationValidationHelperTest`, `SafetyConfidenceHelperTest` (pure JVM validators) plus `ContactsApiTest`, `JourneyIntegrationTest`, `SosApiTest`, `TokenRefreshTest` (`OkHttp MockWebServer` tests verifying Retrofit serialization and synchronized 401 refresh).

---

## 4. Software Engineering Concepts Used in This Project

1. **Layered Architecture (`Controller -> Service -> Repository`):** Separates HTTP handling (`JourneyController`) from business rules (`JourneyService`) and SQL queries (`JourneyRepository`).
2. **Dependency Injection & Constructor Injection:** Spring injects interfaces like `RoutingProvider` or `SmsGatewayAdapter` into constructors (`RoutingService`, `RecipientOtpOutboxService`), making it easy to swap `dev-mock` for `graphhopper` or `http` without rewriting business logic.
3. **Interface + Adapter Pattern:** `AuditKmsClient`, `SmsGatewayAdapter`, `EmailDeliveryAdapter`, `PushDeliveryAdapter`, and `RoutingProvider` define contracts implemented by separate dev-mock and production HTTP adapters.
4. **DTOs & Java `record`s:** Immutable data carriers (`ScoredRouteDto`, `GeocodingPlaceDto`, `ApiResponse<T>`) prevent exposing internal JPA entities (like `User.passwordHash`) over JSON.
5. **JPA Entities & `@MappedSuperclass` Inheritance:** `BaseEntity` provides `UUID id`, `createdAt`, and `updatedAt` to domain entities (`User`, `Journey`, `EmergencyContact`, `SosEvent`).
6. **Composition:** `JourneyService` composes `RoutingService` and `RouteDeviationDetector` rather than inheriting from them.
7. **Enums:** Fixed state machines (`JourneyStatus`, `VerificationStatus`, `ConsentStatus`, `SosStatus`, `LeaseState`) prevent invalid typos in DB and Java code.
8. **Centralized Exception Handling:** `@RestControllerAdvice` (`GlobalExceptionHandler`) catches `AuthException`, `ContactException`, `RateLimitExceededException`, and `ServiceUnavailableException` and returns uniform `ApiResponse.error(...)` JSON.
9. **Database Transactions & Pessimistic Locking:** `@Transactional` ensures all-or-nothing DB writes; `@Lock(LockModeType.PESSIMISTIC_WRITE)` (`SELECT ... FOR UPDATE`) serializes concurrent edits to contacts, OTP attempts, and `revocation_watermark`.
10. **Transactional Outbox Pattern:** `RecipientOtpOutboxService` saves encrypted OTPs to `notification_outbox` in DB before making external HTTP SMS calls, guaranteeing no lost or duplicate alerts if the server crashes mid-request.
11. **Scheduled Background Jobs + ShedLock:** `@Scheduled` + `@SchedulerLock` on `GpsRetentionService` (24h GPS purge) and `SosService` (delivery retries) ensure only one backend instance runs each job at a time.
12. **Client State Management (Zustand) & React Hooks:** `useAuthStore` holds in-memory tokens; `useState`/`useEffect` drive form state, API loading/error states, and `watchPosition` lifecycles.
13. **Android Foreground Service:** `JourneyTrackingForegroundService` keeps GPS tracking alive with a visible notification when the screen locks or the user switches apps.
