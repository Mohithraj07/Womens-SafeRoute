# 02 — Backend Modules and Complete Workflows

While [01_BACKEND_FILE_BY_FILE.md](file:///Users/mohithrajs/Documents/My%20Projects/Womens-SafeRoute/artifacts/final/project-learning-guide/01_BACKEND_FILE_BY_FILE.md) explains each Java file individually, this document explains how the backend packages collaborate as cohesive **modules**—tracing data from HTTP/WebSocket entry through services, repositories, scheduled jobs, and external adapters.

---

## 1. Authentication, Users & Session Module (`auth` + `users`)

- **What it does:** Registers users, verifies phone/email via 6-digit OTPs, issues short-lived JWT access tokens (`15 min`) paired with rotating opaque refresh tokens (`7 days`), manages active device sessions, and provides dev-only CLI admin provisioning.
- **Files involved:** `AuthController`, `UserController`, `AuthService`, `UserService`, `JwtService`, `JwtAuthenticationFilter`, `RefreshTokenService`, `RefreshCookieHelper`, `OtpService`, `RateLimitService`, `TokenHashService`, `InputNormalizer`, `PasswordPolicyValidator`, `DevAdminBootstrapRunner`, `DevAdminPromoteRunner`.
- **Database tables:** `users`, `roles`, `user_roles`, `user_devices`, `refresh_tokens`, `otp_verifications`.
- **APIs exposed:** `/api/v1/auth/{register,verify-otp,resend-otp,login,refresh,logout,logout-all,forgot-password,reset-password,change-password}` and `/api/v1/users/{me,me/sessions,me/sessions/{id},me/sessions/others}`.
- **Web vs Mobile handling:**
  - `ClientType.WEB`: `AuthController` places the raw refresh token inside an `HttpOnly` cookie (`saferoute_refresh_token` scoped to `/api/v1/auth`) + `XSRF-TOKEN` cookie, returning `refreshToken = null` in JSON. `/refresh` and `/logout` verify double-submit CSRF.
  - `ClientType.MOBILE`: Returns `refreshToken` in JSON; Android saves both tokens in `EncryptedTokenStore` and sends `X-Refresh-Token` when listing/revoking sessions.
- **Security & Error Handling:**
  - `RateLimitService` limits login (`8/15m`), OTP issue (`5/15m`), OTP verify (`10/15m`), and forgot-password (`5/15m`) using HMAC-SHA256 pseudonymized identifiers so emails/phones are not leaked as raw Redis keys.
  - Reusing a rotated or revoked refresh token immediately revokes the **entire `tokenFamilyId`**, stopping stolen-token replay.
  - `JwtAuthenticationFilter` explicitly rejects recipient-scoped tokens (`aud = saferoute-recipient`) so a recipient can never call user endpoints.

---

## 2. Emergency Contacts & Consent Module (`contacts`)

- **What it does:** Manages up to **10 active emergency contacts** per user with `PRIMARY`/`SECONDARY` priority ordering, phone OTP verification, and independent live-sharing consent invitations.
- **Files involved:** `ContactController`, `EmergencyContactService`, `ContactVerificationService`, `ContactInvitationService`, `PhoneNumberNormalizer`, `ContactMapper`, `ContactConsentRevokedEvent`.
- **Database tables:** `emergency_contacts`, `contact_verifications`, `contact_invitations`, `notification_dispatch_logs`.
- **APIs exposed:** `/api/v1/contacts` (CRUD, `/priorities`, `/{id}/verify/send`, `/{id}/verify/confirm`, `/{id}/invite`, `/{id}/consent/revoke`, public `/invitations/respond`).
- **Key Business Rules:**
  - `EmergencyContactService` locks the owner `User` row (`FOR UPDATE`) during create/update/delete/reorder to prevent concurrent requests from exceeding 10 active contacts or breaking contiguous `priority_order` (`PRIMARY` must precede `SECONDARY`).
  - Changing a contact's phone number resets `verification_status` to `UNVERIFIED` and invalidates pending OTPs.
  - **SOS Eligibility vs Live Sharing Eligibility:** `isSosEligible()` requires `active && VERIFIED`. `isLiveLocationSharingEligible()` additionally requires `consentStatus == ACCEPTED`.
  - When consent is revoked (`POST /{id}/consent/revoke`), `ContactInvitationService` publishes `ContactConsentRevokedEvent`, triggering `RevocationBarrierService.onContactConsentRevoked()` (`AFTER_COMMIT`) to shut down all active live-location shares for that contact.
- **Important Dev Adapter Note:** Phase 2 contact verification/invitation dispatches currently use `NotificationDispatchService`, which logs `MOCK_SENT` to `notification_dispatch_logs`.

---

## 3. Geocoding, Routing & Safety Intelligence Module (`geocoding` + `routing` + `safety`)

- **What it does:** Converts place names to coordinates via Nominatim, computes walking/driving route alternatives via GraphHopper, collects and moderates safety observations, and scores candidate routes.
- **Files involved:** `GeocodingController`, `NominatimGeocodingService`, `RoutingController`, `RoutingService`, `GraphHopperRoutingAdapter`, `DevMockRoutingAdapter`, `SafetyObservationController`, `SafetyObservationService`, `LocalOsmPbfSafetyImporter`, `SafetyScoreCalculator`.
- **Database tables:** `safety_factor_observations` (PostGIS `geography(Point,4326)` + GIST index), `safety_import_runs`.
- **APIs exposed:** `/api/v1/geocoding/{search,reverse}`, `/api/v1/routes/{calculate,health}`, `/api/v1/safety/observations/*`.
- **How Data Flows:**
  1. **Explicit Place Search:** Web/Android only call `GET /api/v1/geocoding/search` on explicit Submit/Search (no search-as-you-type). `NominatimGeocodingService` checks its 15-min cache; on miss, an atomic Redis Lua script enforces `>= 1,050 ms` global spacing across all backend instances (**failing closed with HTTP 503 if Redis is down**).
  2. **Route Generation:** `RoutingService` calls `GraphHopperRoutingAdapter` (`foot` or `car`, up to 3 `alternative_route` paths). Production config forbids `dev-mock` routing.
  3. **Safety Scoring (`SafetyScoreCalculator`):** Queries `APPROVED`, unexpired observations matching `%.3f,%.3f` geohashes along route points. Computes segment safety from **Lighting (35%) + Police (20%) + Hospital (20%) + Public Activity (15%) + CCTV (10%)**, then ranks routes at **45% Safety + 35% Time + 20% Distance**. Unverified/pending/rejected/expired observations are ignored; missing data defaults to `50.0` with `0.0` confidence and warning banners.
  4. **Safety Ingestion & Moderation:** Community submissions (`POST /safety/observations`), optional Overpass API imports (`<= 0.05°` bbox), and `LocalOsmPbfSafetyImporter` (2-pass streaming reader over `india-region.osm.pbf` with batches of 200 and `(OSM_PBF_LOCAL, sourceOsmId)` deduplication) all enter as **`PENDING`**. Only `MODERATOR`/`ADMIN` review can transition an observation to `APPROVED` or `REJECTED`.

---

## 4. Journeys, GPS Tracking, Deviation & Retention Module (`journeys` + `incidents` + `GpsRetentionService`)

- **What it does:** Manages the full journey lifecycle (`PLANNED -> ACTIVE -> COMPLETED/CANCELLED`), streams GPS coordinates, detects off-route deviations, places 90-day incident evidence holds, and purges raw GPS points after 24 hours.
- **Files involved:** `JourneyController`, `JourneyService`, `RouteDeviationDetector`, `IncidentEvidenceHold`, `IncidentEvidenceHoldRepository`, `GpsRetentionService`, `LocationUpdateRepository`.
- **Database tables:** `journeys`, `journey_routes`, `location_updates`, `route_deviation_events`, `incident_evidence_holds`, `shedlock`.
- **Real Interaction Trace (`POST /api/v1/journeys/{id}/locations`):**
  1. `JourneyService.ingestLocation()` locks the `Journey` row `FOR UPDATE` and verifies `status == ACTIVE`.
  2. `RouteDeviationDetector.evaluate()` rejects noisy (`accuracy > 50m`), stale (`> 60s`), or physically implausible (`> 55 m/s` jump) readings.
  3. Valid readings compute perpendicular distance to the selected route's GeoJSON polyline: `> 75 m` increments `deviationCount` (3 consecutive readings trigger a `DETECTED` `RouteDeviationEvent` with 120s cooldown); `<= 65 m` resets the counter and logs `RESOLVED_RETURNED_TO_ROUTE`.
  4. Saves `LocationUpdate`, caches latest position in Redis (`15m` TTL), and broadcasts over WebSocket to authorized live-share recipients.
- **Retention & Evidence Hold:** `GpsRetentionService` runs on a ShedLock-protected schedule (`gpsRetentionPurgeJob`, every 15m), releasing expired holds and deleting raw `location_updates` older than 24h for `COMPLETED`/`CANCELLED` journeys—**except** rows protected by `incident_hold = TRUE` (90-day SOS/incident holds).

---

## 5. Live Location Sharing, Recipient Auth & Multi-Node Fencing (`location` + `notifications` + `audit`)

- **What it does:** Lets an owner share an active journey with a consented contact, authenticates the recipient via OTP outbox + recipient-scoped JWT + single-use WebSocket ticket, and guarantees immediate revocation across WebSocket nodes.
- **Files involved:** `RecipientAuthController`, `RecipientJourneyController`, `RecipientOtpOutboxService`, `OtpCryptoService`, `RecipientWsTicketService`, `RecipientWebSocketHandshakeInterceptor`, `RecipientWebSocketHandler`, `RecipientWebSocketRegistry`, `TrackedRecipientSession`, `RevocationBarrierService`, `GatewayAndEdgeRegistrationService`, `NetworkFencingController`, `AuditPseudonymizationService`.
- **Database tables:** `location_shares`, `location_share_activation_tokens`, `recipient_access_sessions`, `notification_outbox`, `recipient_ws_tickets`, `revocation_watermark`, `revocation_events`, `ws_gateway_leases`, `ws_edge_leases`, `recipient_access_audit_logs`, `audit_pseudonym_keys`.
- **Crash-Safe Recipient Activation & WS Connection:**
  1. Owner calls `POST /journeys/{id}/shares`, receiving an `activationToken` (stored as `tokenHmac`).
  2. Recipient requests OTP (`POST /recipient-auth/challenge`). `RecipientOtpOutboxService` encrypts the 6-digit OTP with AES-256-GCM in `notification_outbox`, commits `DISPATCH_COMMITTED` before calling `SmsGatewayAdapter`, retries up to 3x, and wipes `otpCiphertext` once accepted/terminal.
  3. Recipient verifies OTP (`POST /recipient-auth/activate`) -> receives a recipient JWT (`aud=saferoute-recipient`, `ROLE_RECIPIENT`).
  4. Recipient fetches `POST /recipient/ws-ticket` (60s single-use) and connects to `/ws/recipient` via `Sec-WebSocket-Protocol: saferoute.v1, ticket.<raw>`.
- **Immediate Revocation Barrier:** When the owner revokes a share or revokes contact consent, `RevocationBarrierService` increments `authVersion` and `RevocationWatermark`, closes all local `TrackedRecipientSession`s, checks remote gateway/edge ACKs, and invokes `NetworkFencingController` if any peer is stale/unacked. Every WS frame re-checks `authVersion` before writing.

---

## 6. SOS & Emergency Notifications Module (`sos`)

- **What it does:** Triggers durable emergency alerts to verified contacts, places a 90-day evidence hold on the active journey, retries failed deliveries, and surfaces Indian emergency helplines.
- **Files involved:** `SosController`, `SosService`, `EmailDeliveryAdapter` (`DevMockEmailDeliveryAdapter`, `WebhookOrSmtpEmailAdapter`), `PushDeliveryAdapter` (`DevMockPushDeliveryAdapter`, `FcmHttpPushAdapter`), `SmsGatewayAdapter`.
- **Database tables:** `sos_events`, `sos_notification_deliveries`, `user_push_tokens`, `notification_dispatch_logs`.
- **APIs exposed:** `POST /api/v1/sos/activate`, `/{id}/cancel`, `/{id}/resolve`, `/{id}/retry`, `GET /api/v1/sos`, `/emergency-resources`, `GET /api/v1/notifications/history`, `POST /api/v1/notifications/push-token`.
- **Key Rules:**
  - `DO_NOT_DISTURB` / `UNAVAILABLE` contact availability **never** suppresses SOS alerts.
  - Each `(sosEventId, contactId, channel)` delivery uses a unique `idempotencyKey` to prevent duplicate alerts on retries.
  - `SosService.processScheduledRetries()` runs every 30s under ShedLock (`sosRetryJob`, max 3 auto-retries).
  - `/emergency-resources` returns Indian numbers `112`, `181`, `1091`, `108` with `autoDispatchSupported = false` and an explicit disclaimer.

---

## 7. Audit & KMS Module (`audit`)

- **What it does:** Maintains tamper-evident SHA-256 hash-chained `recipient_access_audit_logs`, pseudonymizes user references (`ps_<keyId>_<hash>`), rotates/retires/destroys pseudonym keys via `AuditKmsClient` (`local` dev AES-GCM or `http` external KMS), and logs every authorized/denied re-identification attempt in `audit_pseudonym_access_logs`.
- **APIs exposed:** `@PreAuthorize("hasRole('ADMIN')")` `POST /api/v1/admin/audit/keys/{rotate,{keyId}/retire,{keyId}/destroy}` and `POST /api/v1/admin/audit/records/{recordId}/reidentify`.
