# 01 — Backend Complete File-by-File Explanation (219 Java Files)

The Spring Boot backend (`backend/src/main/java/com/saferoute/`) contains **219 Java files** organized into **1 root application class** and **13 domain packages**. Every file below was inspected directly from source.

---

## 1. Root Entry Point (`com.saferoute` — 1 file)

### `SafeRouteApplication.java`
- **Path / Kind:** `backend/src/main/java/com/saferoute/SafeRouteApplication.java` | `class` (`@SpringBootApplication(exclude = {UserDetailsServiceAutoConfiguration.class})`)
- **Why it exists:** Bootstraps Spring Boot component scanning across `com.saferoute.*`. Excludes `UserDetailsServiceAutoConfiguration` so Spring does not generate a default random password/in-memory user, because authentication uses custom JWT filters (`JwtAuthenticationFilter`, `RecipientJwtAuthenticationFilter`).
- **Methods:** `main(String[] args)` calls `SpringApplication.run(SafeRouteApplication.class, args)`.

---

## 2. Package `com.saferoute.common` (18 files)
Provides shared infrastructure, security configuration, base entities, health monitoring, and centralized exception handling.

| File | Kind | Responsibility & Key Details |
|---|---|---|
| `common/config/JpaAuditingConfig.java` | `@Configuration` | `@EnableJpaAuditing(dateTimeProviderRef = "auditingDateTimeProvider")`; supplies UTC `OffsetDateTime` for `@CreatedDate`/`@LastModifiedDate`. |
| `common/config/OpenApiConfig.java` | `@Configuration` | Conditional on `springdoc.api-docs.enabled`; builds `OpenAPI` metadata ("Women's SafeRoute API", v1). |
| `common/config/ProductionConfigurationValidator.java` | `@Component` | `@PostConstruct validate()`: Aborts boot in `saferoute.environment=production` if secrets are blank/<32 bytes/dev defaults, `cookieSecure=false`, Swagger enabled, `otpDevExpose=true`, or dev-mock adapters (`OtpProvider`, `DevMockSmsGatewayAdapter`, `DevLocalAuditKmsClient`, `dev-mock` routing, `local` fencing) are active. |
| `common/config/RestAccessDeniedHandler.java` | `@Component` | Implements `AccessDeniedHandler`; returns HTTP 403 JSON `ApiResponse.error("Access denied")`. |
| `common/config/RestAuthenticationEntryPoint.java` | `@Component` | Implements `AuthenticationEntryPoint`; returns HTTP 401 JSON `ApiResponse.error("Authentication required")`. |
| `common/config/SchedulingConfig.java` | `@Configuration` | `@EnableScheduling` gated by `saferoute.scheduling.enabled=true` (disabled in unit tests). |
| `common/config/SecurityConfig.java` | `@Configuration` | `@EnableWebSecurity`, `@EnableMethodSecurity`. Configures stateless JWT filter chain (`JwtAuthenticationFilter` before `UsernamePasswordAuthenticationFilter`, `RecipientJwtAuthenticationFilter` after), `BCryptPasswordEncoder(12)`, CORS from `saferoute.security.cors-allowed-origins`, permits public auth/health/invitation/recipient-auth/WS endpoints, gates `/api/v1/recipient/**` to `ROLE_RECIPIENT`, and gates Swagger to non-production. |
| `common/config/ShedLockConfig.java` | `@Configuration` | `@EnableSchedulerLock(defaultLockAtMostFor = "PT5M")`; creates JDBC `LockProvider` using DB time (`shedlock` table) so scheduled jobs run once across multiple backend instances. |
| `common/config/WebSocketConfig.java` | `@Configuration` | `@EnableWebSocket`; maps `/ws/recipient` to `RecipientWebSocketHandler` with `RecipientWebSocketHandshakeInterceptor` and configured CORS origins. |
| `common/controller/HealthController.java` | `@RestController` | `GET /api/v1/health` -> returns `ApiResponse<HealthStatusDto>` (`UP`, service name, version, environment, UTC timestamp). |
| `common/dto/ApiResponse.java` | `record` | Standard JSON envelope `(boolean success, String message, T data, OffsetDateTime timestamp)` with `ok(msg, data)` and `error(msg)` factories. |
| `common/dto/HealthStatusDto.java` | `record` | `(status, service, version, environment, timestamp)` returned by `HealthController`. |
| `common/entity/BaseEntity.java` | `@MappedSuperclass` | Provides UUID `@Id`, `@CreatedDate createdAt`, and `@LastModifiedDate updatedAt` inherited by domain entities. |
| `common/exception/GlobalExceptionHandler.java` | `@RestControllerAdvice` | Maps exceptions to `ApiResponse`: `ResourceNotFoundException` (404), `ServiceUnavailableException` (503), `AuthException`/`ContactException` (custom status), `RateLimitExceededException` (429 + `Retry-After`), `AccessDeniedException` (403), `MethodArgumentNotValidException` (400 field errors), `IllegalArgumentException` (400), generic `Exception` (500). |
| `common/exception/ResourceNotFoundException.java` | `class` | RuntimeException mapped to 404. |
| `common/exception/ServiceUnavailableException.java` | `class` | RuntimeException mapped to 503 (e.g., Redis down during Nominatim throttling). |
| `common/monitoring/SafeRouteHealthAndMetrics.java` | `@Component` | Actuator `HealthIndicator` (`saferouteDependencies`, UP iff `AuditKmsClient.isAvailable()`) + Micrometer gauges (`saferoute.ws.active_sessions`, `saferoute.gps.purged_total`, `saferoute.gps.purge_failures`). |
| `common/security/ClientIpResolver.java` | `@Component` | `resolveClientIp(HttpServletRequest)`: Only reads `X-Forwarded-For` right-to-left if `remoteAddr` is in `saferoute.security.trusted-proxies`, preventing IP spoofing. |

---

## 3. Package `com.saferoute.auth` (40 files)
Handles registration, OTP verification, JWT issuance/validation, refresh token rotation, rate limiting, and dev admin CLIs.

### Controllers & Bootstrappers
- **`auth/controller/AuthController.java`** (`@RestController`, `@RequestMapping("/api/v1/auth")`):
  - `POST /register` (`201`) -> `AuthService.register()`
  - `POST /verify-otp` (`200`) -> `AuthService.verifyOtp()`
  - `POST /resend-otp` (`200`) -> `AuthService.resendOtp()`
  - `POST /login` (`200`) -> `AuthService.login()`; sets `HttpOnly` refresh + `XSRF-TOKEN` cookies via `RefreshCookieHelper` when `ClientType.WEB`.
  - `POST /refresh` (`200`) -> validates CSRF for cookie auth, rotates refresh token via `AuthService.refresh()`.
  - `POST /logout` (`200`) -> revokes refresh token and clears cookies.
  - `POST /logout-all` (`200`) -> revokes all user sessions and clears cookies.
  - `POST /forgot-password` / `POST /reset-password` / `POST /change-password` (`200`).
- **`auth/bootstrap/DevAdminBootstrapRunner.java`** (`@Profile("dev-admin-bootstrap")`, `CommandLineRunner`): Interactive CLI to create a verified `ADMIN` account (`saferoute.environment == development` only), clears password `char[]` in `finally`.
- **`auth/bootstrap/DevAdminPromoteRunner.java`** (`@Profile("dev-admin-promote")`, `CommandLineRunner`): Interactive CLI to promote an existing account (matched by both normalized email and mobile + `'PROMOTE'` confirmation) to `ADMIN` without overwriting its password.

### Services, Filters & Validation
- **`auth/service/AuthService.java`** (`@Service`): Orchestrates registration (`PENDING_VERIFICATION` + `USER` role + OTP), OTP verification (`REGISTRATION` activates account), rate-limited login (8/15m by HMAC identifier), refresh rotation, logout/logout-all, and password reset/change (revoking all sessions).
- **`auth/service/JwtService.java`** (`@Service`): Signs and validates HMAC-SHA JWTs for standard users (`sub=userId`, `email`, `roles`, `sid`, `iss`) and recipient sessions (`aud=saferoute-recipient`, `rsid`, `shareId`, `journeyId`, `authVersion`, `scope=["LOCATION_READ"]`). *(1-arg `generateAccessToken(User)` is a legacy convenience overload delegating with `sid=null`.)*
- **`auth/service/JwtAuthenticationFilter.java`** (`OncePerRequestFilter`): Extracts Bearer JWT, rejects recipient-audience tokens, loads `User` from `UserRepository`, requires `AccountStatus.ACTIVE`, sets `SecurityContextHolder` principal (`UUID`) and `JwtAuthenticationDetails(sessionId, webDetails)`.
- **`auth/service/RecipientJwtAuthenticationFilter.java`** (`OncePerRequestFilter`): Runs only on `/api/v1/recipient/**`. Validates recipient JWT against `RecipientAccessSession` (active/unexpired), `LocationShare` (active/unexpired/matching `authVersion`), and `EmergencyContact.isLiveLocationSharingEligible()`, setting `RecipientPrincipal` with `ROLE_RECIPIENT`.
- **`auth/service/RefreshTokenService.java`** (`@Service`): Creates `UserDevice` + `RefreshToken` (`tokenFamilyId`), rotates tokens in `@Transactional(noRollbackFor = AuthException.class)`, and **revokes the entire token family** if a revoked or already-replaced token is reused.
- **`auth/service/RefreshCookieHelper.java`** (`@Component`): Sets/clears `saferoute_refresh_token` (`HttpOnly`, path `/api/v1/auth`) and `XSRF-TOKEN` cookies; validates double-submit `X-XSRF-TOKEN` or `X-Requested-With: XMLHttpRequest`.
- **`auth/service/OtpService.java`** (`@Service`): Rate-limits (5/15m issue, 10/15m verify), enforces 60s resend cooldown, hashes 6-digit `SecureRandom` OTPs via `TokenHashService`, exposes `devOtp` only when `devExposeInResponse && environment==development`.
- **`auth/service/OtpProvider.java`** (`interface`) & **`DevMockOtpProvider.java`** (`@Component`): Contract for auth OTP delivery; mock logs masked destination in dev.
- **`auth/service/RateLimitService.java`** (`@Service`): Redis atomic Lua (`INCR`+`EXPIRE`+`TTL`) rate limiter with in-memory fallback for non-strict calls and fail-closed `ServiceUnavailableException` for `checkAndIncrementStrict` in production; `hashIdentifier` pseudonymizes emails/mobiles via HMAC-SHA256.
- **`auth/service/TokenHashService.java`** (`@Service`): Peppered HMAC-SHA256 hashing (`>=32`-byte pepper enforced) and constant-time `MessageDigest.isEqual` verification.
- **`auth/service/JwtAuthenticationDetails.java`** (`record`) & **`RecipientPrincipal.java`** (`record`): Authentication principal/details holders.
- **`auth/validation/InputNormalizer.java`**: Normalizes emails (`trim().toLowerCase()`) and Indian mobile numbers (`+91[6-9]\d{9}`).
- **`auth/validation/PasswordPolicyValidator.java`**: Enforces 8..128 chars with upper, lower, digit, and special character.

### Entities, Repositories, DTOs & Exceptions
- **Entities:** `UserDevice` (`user_devices`), `RefreshToken` (`refresh_tokens`), `OtpVerification` (`otp_verifications`), enums `ClientType` (`WEB`, `MOBILE`), `DeviceType` (`WEB`, `ANDROID`, `UNKNOWN`), `OtpPurpose` (`REGISTRATION`, `PASSWORD_RESET`).
- **Repositories:** `OtpVerificationRepository`, `RefreshTokenRepository` (with `revokeFamily`, `revokeAllForUser`, `revokeOtherSessionsForUser`), `UserDeviceRepository`.
- **Exceptions:** `AuthException(HttpStatus, msg)`, `RateLimitExceededException(retryAfterSeconds, msg)`.
- **DTOs (11 records):** `RegisterRequest`, `RegisterResponse`, `VerifyOtpRequest`, `ResendOtpRequest`, `OtpDispatchResultDto`, `LoginRequest`, `AuthResponse`, `RefreshRequest`, `ForgotPasswordRequest`, `ResetPasswordRequest`, `ChangePasswordRequest`.

---

## 4. Package `com.saferoute.users` (12 files)
Manages user accounts, roles, profiles, and active device sessions.

- **`users/controller/UserController.java`** (`@RequestMapping("/api/v1/users")`): `GET /me`, `PATCH /me`, `GET /me/sessions`, `DELETE /me/sessions/{sessionId}`, `DELETE /me/sessions/others`.
- **`users/service/UserService.java`**: `getProfile`, `updateProfile`, `listActiveSessions`, `revokeSession` (blocks revoking current session with 400), `revokeOtherSessions`. *(Note: 2-arg overloads of `listActiveSessions`/`revokeSession`/`revokeOtherSessions` are legacy/test overloads.)*
- **`users/mapper/UserMapper.java`**: Converts `User` -> `UserProfileDto` with sorted role names.
- **Entities & Enums:** `User` (`users`, EAGER `@ManyToMany roles`), `Role` (`roles`), `RoleName` (`USER`, `MODERATOR`, `ADMIN`), `AccountStatus` (`PENDING_VERIFICATION`, `ACTIVE`, `SUSPENDED`, `DISABLED`).
- **Repositories:** `UserRepository` (with `findByIdForUpdate` pessimistic lock), `RoleRepository`.
- **DTOs:** `UserProfileDto`, `UpdateProfileRequest`, `SessionDto`.

---

## 5. Package `com.saferoute.contacts` (28 files)
Manages emergency contacts (up to 10 active per user), phone OTP verification, priority ordering, and explicit live-sharing consent.

- **`contacts/controller/ContactController.java`** (`@RequestMapping("/api/v1/contacts")`): Authenticated CRUD (`POST`, `GET`, `PATCH`, `DELETE`), `PATCH /priorities`, `POST /{id}/verify/send`, `POST /{id}/verify/confirm`, `POST /{id}/invite`, `POST /{id}/consent/revoke`, and public `POST /invitations/respond`.
- **`contacts/service/EmergencyContactService.java`**: Pessimistic-locks owner `User`, enforces max 10 active contacts, rejects self-phone & duplicates (`409`), validates `EMAIL` channel has email, recompacts `priorityOrder` (`PRIMARY` before `SECONDARY`), resets verification if phone changes.
- **`contacts/service/ContactVerificationService.java`**: Sends 6-digit phone OTP (`5/15m` limit, 60s cooldown) and verifies (`10/15m`, max attempts marks `FAILED`, success marks `VERIFIED`).
- **`contacts/service/ContactInvitationService.java`**: Issues 32-byte hashed `ContactInvitation` tokens, processes public `ACCEPT`/`DECLINE` (with `ClientIpResolver` IP rate limit), and revokes consent (`ConsentStatus.REVOKED` + publishes `ContactConsentRevokedEvent`).
- **`contacts/service/ContactConsentRevokedEvent.java`**: Spring event `(UUID contactId)` consumed by `RevocationBarrierService` after commit.
- **`contacts/validation/PhoneNumberNormalizer.java`**: Supports Indian (`+91`/`0`/`91`/10-digit) and international E.164 numbers.
- **`contacts/mapper/ContactMapper.java`** & **`contacts/exception/ContactException.java`**.
- **Entities & Enums:** `EmergencyContact` (`emergency_contacts`, with `isSosEligible()` and `isLiveLocationSharingEligible()`), `ContactVerification` (`contact_verifications`), `ContactInvitation` (`contact_invitations`), `PriorityTier`, `VerificationStatus`, `ConsentStatus`, `AvailabilityStatus`, `NotificationChannel`, `InvitationStatus`, `InvitationAction`.
- **Repositories:** `EmergencyContactRepository`, `ContactVerificationRepository`, `ContactInvitationRepository`.
- **DTOs (7 records):** `CreateContactRequest`, `UpdateContactRequest`, `EmergencyContactDto`, `ReorderPrioritiesRequest`, `ConfirmContactOtpRequest`, `RespondInvitationRequest`, `ContactInvitationResultDto`.

---

## 6. Package `com.saferoute.geocoding` (3 files)
- **`geocoding/controller/GeocodingController.java`**: `GET /api/v1/geocoding/search?q=&limit=` and `GET /api/v1/geocoding/reverse?lat=&lng=`, rate-limited at `30/min` per user.
- **`geocoding/service/NominatimGeocodingService.java`**: Proxies to OSM Nominatim with required `User-Agent`, 15-min in-memory cache (max 500 entries), and an **atomic Redis Lua `PSETEX` throttle (`1,050 ms` min interval)** that **fails closed** (`503 ServiceUnavailableException`) if Redis is unavailable. Never logs queries or coordinates.
- **`geocoding/dto/GeocodingPlaceDto.java`**: `(displayName, shortName, latitude, longitude, category, type, countryCode, attribution)`.

---

## 7. Package `com.saferoute.routing` (8 files)
- **`routing/controller/RoutingController.java`**: `POST /api/v1/routes/calculate` and `GET /api/v1/routes/health`.
- **`routing/service/RoutingService.java`**: Selects `GraphHopperRoutingAdapter` or `DevMockRoutingAdapter` (`@PostConstruct` forbids `dev-mock` in `production`), queries `APPROVED`, unexpired `SafetyFactorObservation`s matching `%.3f,%.3f` route geohashes, and ranks via `SafetyScoreCalculator`.
- **`routing/service/GraphHopperRoutingAdapter.java`**: Calls self-hosted GraphHopper `/route` (`foot`/`car`, `alternative_route`, `points_encoded=false`) and `/health`; throws `ServiceUnavailableException` on errors without mock fallback.
- **`routing/service/DevMockRoutingAdapter.java`**: Deterministic synthetic 3-route generator for dev/CI + static `haversineMeters()` helper reused by `RouteDeviationDetector`.
- **`routing/service/RoutingProvider.java`** (`interface`) & **DTOs:** `GeoPoint`, `RouteCalculationRequest`, `RouteCandidate`.

---

## 8. Package `com.saferoute.safety` (19 files)
- **`safety/controller/SafetyObservationController.java`**: `POST /api/v1/safety/observations`, `GET /mine`, `GET /area`, `@PreAuthorize('ADMIN|MODERATOR')` `GET /pending` & `POST /{id}/review`, `@PreAuthorize('ADMIN')` `POST /ingest/osm` (10/min), `GET /ingest/pbf/coverage`, `GET /ingest/pbf/runs`, `POST /ingest/pbf` (5/min, `202 ACCEPTED`).
- **`safety/service/SafetyScoreCalculator.java`**: Ranks routes at **45% Safety + 35% Time + 20% Distance** and computes segment safety (**Lighting 35% + Police 20% + Hospital 20% + Public Activity 15% + CCTV 10%**, neutral `50.0` baseline). Excludes serious-hazard routes when non-hazardous alternatives exist and attaches insufficient-data disclaimers when confidence `<= 0`.
- **`safety/service/SafetyObservationService.java`**: Submits `PENDING` community observations, moderates `APPROVED`/`REJECTED`, queries 3x3 `0.001°` area grid, and runs optional multi-endpoint OSM Overpass ingestion (`<= 0.05°` bbox, cooldown on 429/5xx).
- **`safety/service/LocalOsmPbfSafetyImporter.java`**: Pure Java 21 streaming `.osm.pbf` parser (`india-region.osm.pbf` read-only) with 2-pass Way centroid resolution, `SafetyImportRun` checkpointing/resumability, batches of 200, `(OSM_PBF_LOCAL, sourceOsmId)` deduplication, and strict `PENDING` status without auto-verifying police/hospital flags.
- **Entities & Enum:** `SafetyFactorObservation` (`safety_factor_observations`), `SafetyImportRun` (`safety_import_runs`), `VerificationStatus` (`PENDING`, `APPROVED`, `REJECTED`).
- **Repositories:** `SafetyFactorObservationRepository`, `SafetyImportRunRepository`.
- **DTOs (9 records):** `CreateObservationRequest`, `ReviewObservationRequest`, `OverpassIngestRequest`, `PbfIngestRequest`, `PbfCoverageDto`, `SafetyImportRunDto`, `SafetyObservationDto`, `ScoredRouteDto`, `SegmentSafetyInput`, `FacilitySignal`.

---

## 9. Package `com.saferoute.journeys` (10 files) & `com.saferoute.incidents` (2 files)
- **`journeys/controller/JourneyController.java`**: `POST /api/v1/journeys` (plan), `GET /` (list), `GET /{id}` (detail), `POST /{id}/start`, `/complete`, `/cancel`, `/locations`, `/incident-hold`, `/shares`, `/shares/{shareId}/revoke`.
- **`journeys/service/JourneyService.java`**: Plans routes via `RoutingService`, manages `PLANNED -> ACTIVE -> COMPLETED/CANCELLED` state transitions under `FOR UPDATE` locks, ingests GPS ticks, evaluates deviations, caches latest position in Redis (15m TTL), broadcasts to WebSocket recipients, creates 90-day `IncidentEvidenceHold`s, and creates/revokes `LocationShare`s (calling `RevocationBarrierService`).
- **`journeys/service/RouteDeviationDetector.java`**: Filters GPS quality (`0 < accuracy <= 50m`, staleness `<= 60s`, speed `<= 55 m/s`), triggers deviation after **3 consecutive readings > 75.0 m** (120s cooldown), and resets at **<= 65.0 m** hysteresis.
- **Journey Entities/Repos:** `Journey`, `JourneyRoute`, `JourneyStatus`, `RouteDeviationEvent`, `JourneyRepository`, `JourneyRouteRepository`, `RouteDeviationEventRepository`.
- **Incidents (`incidents/`):** `IncidentEvidenceHold` (`incident_evidence_holds`) and `IncidentEvidenceHoldRepository` (bulk expiration queries clearing `journeys.incident_hold` and `location_updates.incident_hold`).

---

## 10. Package `com.saferoute.location` (30 files)
Implements live location sharing, recipient JWT/WebSocket access, multi-node revocation barriers, network fencing, and 24-hour raw GPS retention purging.

- **Controllers:** `RecipientAuthController` (`POST /api/v1/recipient-auth/{challenge,resend,activate}` with strict IP/token rate limits) and `RecipientJourneyController` (`GET /api/v1/recipient/journeys/current`, `POST /api/v1/recipient/ws-ticket`).
- **WebSocket & Session Lifecycle:**
  - `RecipientWsTicketService`: Issues and atomically consumes single-use HMAC-hashed WS tickets (`60s` TTL).
  - `RecipientWebSocketHandshakeInterceptor`: Authenticates WS handshake via `ticket.<raw>` subprotocol or Bearer recipient JWT.
  - `RecipientWebSocketHandler` (`saferoute.v1`): Registers `TrackedRecipientSession`s and broadcasts `LOCATION_UPDATE` frames only after verifying `LocationShare` active state & `authVersion`.
  - `RecipientWebSocketRegistry` & `TrackedRecipientSession`: Per-share session state machine (`OPEN -> QUIESCING -> TRANSPORT_CLOSING -> DRAINED -> CLOSED` / `UNKNOWN_UNRESOLVED`) ensuring zero stale writes.
- **Multi-Node Revocation & Fencing:**
  - `RevocationBarrierService`: Serializes revocations against `RevocationWatermark FOR UPDATE`, increments `authVersion`, logs `RevocationEvent`, closes local WS sessions, verifies remote peer ACKs (constant-time `peerAckSecret`), and triggers fencing on unacked/expired peers. Also listens to `ContactConsentRevokedEvent`.
  - `GatewayAndEdgeRegistrationService`: Registers and activates WS gateway/edge leases against `revocation_watermark`.
  - `NetworkFencingController`: Uses `HttpInfrastructureFencingDriver` (or `LocalDevFencingDriver` in dev) to withdraw ingress routes, terminate sockets, and verify zero sockets; fails closed to `LeaseState.UNKNOWN`.
- **Scheduled Retention:** `GpsRetentionService` (`@Scheduled`, ShedLock `gpsRetentionPurgeJob`): Releases expired holds, purges raw `LocationUpdate` rows older than 24h in bounded batches (`1000`), and monitors a 26h dead-man alert.
- **Entities (10) & Repositories (9):** `LocationShare`, `LocationShareActivationToken`, `LocationUpdate`, `RecipientAccessSession`, `RecipientWsTicket`, `RevocationEvent`, `RevocationWatermark`, `WsGatewayLease`, `WsEdgeLease`, `LeaseState` + matching JPA repositories.

---

## 11. Package `com.saferoute.notifications` (12 files)
- **`notifications/service/RecipientOtpOutboxService.java`**: Crash-safe transactional outbox (Tx0–Tx3) encrypting recipient OTPs with AES-256-GCM while waiting, committing `DISPATCH_COMMITTED` before HTTP SMS calls, retrying up to 3x, recovering stale `>30s` in-flight rows via `@Scheduled(fixedDelay = 15000)`, and wiping `otpCiphertext` on terminal states.
- **`notifications/service/OtpCryptoService.java`**: `SecureRandom` 6-digit OTPs, 32-byte tokens, HMAC-SHA256, and AES-256-GCM encryption with AAD.
- **`notifications/service/SmsGatewayAdapter.java`** (`interface`), **`DevMockSmsGatewayAdapter`** (`dev-mock`), **`HttpSmsGatewayAdapter`** (`http` with TRAI/DLT fields & `Idempotency-Key`), **`HttpOtpProvider`** (bridges `auth.service.OtpProvider` to `SmsGatewayAdapter`).
- **`notifications/service/NotificationDispatchService.java`**: **Dev mock dispatcher** for Phase 2 contact OTP/invitation logs (`MOCK_SENT`) + `shouldNotifyForEvent()` DND rule helper.
- **Entities/Repos:** `NotificationOutbox` (`notification_outbox`), `NotificationDispatchLog` (`notification_dispatch_logs`), `NotificationDispatchStatus`, `NotificationOutboxRepository` (`FOR UPDATE SKIP LOCKED`), `NotificationDispatchLogRepository`.

---

## 12. Package `com.saferoute.sos` (25 files)
- **`sos/controller/SosController.java`**: `POST /api/v1/sos/{activate,{id}/cancel,{id}/resolve,{id}/retry}`, `GET /api/v1/sos`, `GET /api/v1/sos/{id}`, `GET /api/v1/sos/emergency-resources`, `GET /api/v1/notifications/history`, `POST /api/v1/notifications/push-token`.
- **`sos/service/SosService.java`**: Activates SOS with 90-day `IncidentEvidenceHold` (if `journeyId` set), never suppresses SOS for `DO_NOT_DISTURB` contacts, dispatches via `SmsGatewayAdapter`, `EmailDeliveryAdapter`, and `PushDeliveryAdapter` with unique `idempotencyKey`, retries failed/unknown deliveries manually or via ShedLock `sosRetryJob` (every 30s, max 3 retries), and serves Indian `112/181/1091/108` helplines (`autoDispatchSupported = false`). *(Note: `PUSH` channel currently sends to the user's own active `UserPushToken`, not per-contact tokens.)*
- **Adapters:** `EmailDeliveryAdapter` (`DevMockEmailDeliveryAdapter`, `WebhookOrSmtpEmailAdapter`), `PushDeliveryAdapter` (`DevMockPushDeliveryAdapter`, `FcmHttpPushAdapter`).
- **Entities/Repos/DTOs:** `SosEvent`, `SosStatus`, `SosNotificationDelivery`, `SosDeliveryStatus`, `UserPushToken` + 3 repositories + 9 DTO records.

---

## 13. Package `com.saferoute.audit` (11 files)
- **`audit/controller/AuditAdminController.java`** (`@PreAuthorize("hasRole('ADMIN')")`): `POST /api/v1/admin/audit/keys/rotate`, `/{keyId}/retire`, `/{keyId}/destroy`, and `/records/{recordId}/reidentify`.
- **`audit/service/AuditPseudonymizationService.java`**: Maintains SHA-256 hash-chained `RecipientAccessAuditLog`s, rotates/retires/destroys pseudonym keys wrapped by `AuditKmsClient`, pseudonymizes user refs (`ps_<keyId>_<hash>`), and enforces role-checked re-identification logging every `ALLOWED`/`DENIED` attempt to `AuditPseudonymAccessLog`.
- **KMS Adapters:** `AuditKmsClient` (`DevLocalAuditKmsClient`, `HttpExternalAuditKmsClient`).
- **Entities/Repos:** `RecipientAccessAuditLog`, `AuditPseudonymKey`, `AuditPseudonymAccessLog` + 3 repositories.
