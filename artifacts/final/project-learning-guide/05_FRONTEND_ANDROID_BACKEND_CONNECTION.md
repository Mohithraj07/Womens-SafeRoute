# 05 — How Website, Android App, and Backend Connect

This guide explains how the **React Website**, **Native Java Android App**, and **Java Spring Boot Backend** operate as one unified system, including every REST/WebSocket endpoint and all 7 end-to-end user workflows.

---

## 1. Overall Communication Architecture

1. **Direct vs Proxied Connections:**
   - **Web (`localhost:5173` / Nginx `:80`)** and **Android (`10.0.2.2:8080`)** communicate **only** with the **Spring Boot Backend (`:8080`)** for all user data, routing, geocoding, contacts, and SOS operations.
   - Neither client ever connects directly to PostgreSQL, Redis, GraphHopper, or Nominatim.
   - The **only** external server the clients fetch directly is **OpenFreeMap** (`https://tiles.openfreemap.org/styles/liberty`) to render client-side vector map tiles in MapLibre.
2. **Backend-to-Infrastructure Communication:**
   - **PostgreSQL 16 + PostGIS 3.4:** Persistent data + spatial queries (`location geography(Point, 4326)`).
   - **Redis 7:** Rate-limit counters, atomic 1,050 ms Nominatim global throttle, and 15-min latest journey location cache.
   - **GraphHopper 9.1/11 (`:8989`):** Self-hosted walking/driving route engine over Southern India OSM data.
   - **Nominatim / Overpass / SMS / Email / FCM / KMS:** External HTTP adapters called only by the backend.

---

## 2. REST APIs, HTTP Methods & JSON Explained

- **REST API:** A URL-based contract where the client sends an **HTTP request** (method + URL + headers + optional JSON body) and the Spring Boot controller returns an **HTTP status** (`200`, `201`, `400`, `401`, `403`, `429`, `503`) wrapped in `ApiResponse<T>`:
  ```json
  { "success": true, "message": "...", "data": { ... }, "timestamp": "2026-12-20T04:00:00Z" }
  ```
- **HTTP Methods Used:** `GET` (read data), `POST` (create or trigger an action), `PATCH` (partial update), `DELETE` (remove or revoke).

### Complete API Mapping Table

| Endpoint | Method | Web Caller (`web/src/services/`) | Android Caller (`android/.../network/`) | Backend Controller & Method | Service & DB Tables | Purpose |
|---|---|---|---|---|---|---|
| `/api/v1/health` | `GET` | `api.ts` (`WelcomePage`) | `HealthApi.getHealth` (`MainActivity`) | `HealthController.health` | None | Check backend status |
| `/api/v1/auth/register` | `POST` | `api.ts` (`RegisterPage`) | `AuthApi.register` (`RegisterActivity`) | `AuthController.register` | `AuthService` (`users`, `otp_verifications`) | Register user & send OTP |
| `/api/v1/auth/verify-otp` | `POST` | `api.ts` (`VerifyOtpPage`) | `AuthApi.verifyOtp` (`VerifyOtpActivity`) | `AuthController.verifyOtp` | `AuthService` (`users`, `otp_verifications`) | Verify OTP & activate user |
| `/api/v1/auth/login` | `POST` | `api.ts` (`LoginPage`) | `AuthApi.login` (`LoginActivity`) | `AuthController.login` | `AuthService` (`users`, `refresh_tokens`, `user_devices`) | Authenticate & issue JWT |
| `/api/v1/auth/refresh` | `POST` | `api.ts` (interceptor) | `AuthApi.refresh` (`TokenRefreshAuthenticator`) | `AuthController.refresh` | `RefreshTokenService` (`refresh_tokens`) | Rotate refresh token |
| `/api/v1/auth/logout` / `logout-all` | `POST` | `api.ts` (`AppShell`, `SessionsPage`) | `AuthApi.logout` / `logoutAll` (`ProfileActivity`) | `AuthController.logout` / `logoutAll` | `RefreshTokenService` (`refresh_tokens`) | Revoke current or all sessions |
| `/api/v1/users/me` | `GET`/`PATCH` | `api.ts` (`ProfilePage`) | `AuthApi.getProfile`/`updateProfile` | `UserController.getMyProfile`/`updateMyProfile` | `UserService` (`users`) | Read/update user name |
| `/api/v1/users/me/sessions*` | `GET`/`DELETE` | `api.ts` (`SessionsPage`) | `AuthApi.listSessions`/`revoke*` | `UserController.*Sessions` | `UserService` (`refresh_tokens`) | List/revoke active sessions |
| `/api/v1/contacts*` | `GET/POST/PATCH/DELETE` | `api.ts` (`ContactsPage`) | `ContactsApi.*` (`ContactsActivity`, `AddEdit*`) | `ContactController.*` | `EmergencyContactService` (`emergency_contacts`) | Manage up to 10 contacts |
| `/api/v1/contacts/{id}/verify/*` | `POST` | `api.ts` (`ContactsPage`) | `ContactsApi.*VerificationOtp` (`ContactDetail*`) | `ContactController.*VerificationOtp` | `ContactVerificationService` (`contact_verifications`) | Verify contact phone via OTP |
| `/api/v1/contacts/{id}/invite` & `/consent/revoke` | `POST` | `api.ts` (`ContactsPage`) | `ContactsApi.sendInvitation`/`revokeConsent` | `ContactController.sendInvitation`/`revokeConsent` | `ContactInvitationService` (`contact_invitations`) | Request/revoke live-share consent |
| `/api/v1/contacts/invitations/respond` | `POST` | `api.ts` (`RespondInvitationPage`) | `ContactsApi.respondToInvitation` | `ContactController.respondToInvitation` | `ContactInvitationService` (`contact_invitations`) | Public accept/decline consent |
| `/api/v1/geocoding/search` & `/reverse` | `GET` | `geocodingApi.ts` (`JourneyPage`) | `JourneyApi.searchPlaces`/`reverseGeocode` | `GeocodingController.search`/`reverse` | `NominatimGeocodingService` (Redis throttle) | Explicit place search & reverse |
| `/api/v1/routes/calculate` | `POST` | *(via `/journeys`)* | *(via `/journeys`)* | `RoutingController.calculateRoutes` | `RoutingService` -> GraphHopper + `safety_factor_observations` | Direct route scoring API |
| `/api/v1/journeys` | `POST`/`GET` | `journeysApi.ts` (`JourneyPage`, `History`) | `JourneyApi.planJourney`/`listJourneys` | `JourneyController.planJourney`/`listJourneys` | `JourneyService` (`journeys`, `journey_routes`) | Plan & list journeys |
| `/api/v1/journeys/{id}/start`, `/complete`, `/cancel` | `POST` | `journeysApi.ts` (`JourneyPage`) | `JourneyApi.startJourney`/`completeJourney` | `JourneyController.start`/`complete`/`cancel` | `JourneyService` (`journeys`, `location_shares`) | Transition journey state |
| `/api/v1/journeys/{id}/locations` | `POST` | `journeysApi.ts` (`JourneyPage`) | `JourneyApi.ingestLocation` (`ForegroundService`) | `JourneyController.ingestLocation` | `JourneyService`, `RouteDeviationDetector` (`location_updates`, `route_deviation_events`) | Stream GPS & detect off-route |
| `/api/v1/journeys/{id}/shares*` | `POST` | `journeysApi.ts` (`JourneyPage`) | *(Web only)* | `JourneyController.createShare`/`revokeShare` | `JourneyService`, `RevocationBarrierService` (`location_shares`, `location_share_activation_tokens`) | Start/stop live sharing |
| `/api/v1/recipient-auth/*` | `POST` | `journeysApi.ts` (`RecipientSharePage`) | *(Web only)* | `RecipientAuthController.*` | `RecipientOtpOutboxService` (`notification_outbox`, `recipient_access_sessions`) | Recipient OTP & JWT activation |
| `/api/v1/recipient/journeys/current` & `/ws-ticket` | `GET`/`POST` | `journeysApi.ts` (`RecipientSharePage`) | *(Web only)* | `RecipientJourneyController.*` | `RecipientWsTicketService` (`recipient_ws_tickets`) | Read shared GPS & get WS ticket |
| `/ws/recipient` | `WS` | `RecipientSharePage` | *(Web only)* | `RecipientWebSocketHandshakeInterceptor` + `Handler` | `TrackedRecipientSession` (Redis/DB) | Stream real-time GPS frames |
| `/api/v1/sos/*` & `/notifications/history` | `POST`/`GET` | `sosApi.ts` (`SosPage`, `NotificationsPage`) | `SosApi.*` (`SosActivity`) | `SosController.*` | `SosService` (`sos_events`, `sos_notification_deliveries`, `incident_evidence_holds`) | SOS activation, retry, helplines |
| `/api/v1/safety/observations/*` | `GET`/`POST` | `safetyApi.ts` (`SafetyObservationsPage`) | *(Web only)* | `SafetyObservationController.*` | `SafetyObservationService`, `LocalOsmPbfSafetyImporter` (`safety_factor_observations`, `safety_import_runs`) | Submit, review & import safety |
| `/api/v1/admin/audit/*` | `POST` | *(Admin API)* | *(Admin API)* | `AuditAdminController.*` | `AuditPseudonymizationService` (`audit_pseudonym_*`) | Rotate/retire/destroy KMS keys |

---

## 3. Web vs Android Authentication Comparison

| Aspect | React Website (`web/`) | Native Android (`android/`) |
|---|---|---|
| **Login `clientType`** | `"WEB"` (`LoginPage.tsx`) | `"MOBILE"` (`LoginRequest.java`) |
| **Access Token (15m)** | Stored **only in memory** (`useAuthStore` Zustand) | Stored in `EncryptedTokenStore` (`EncryptedSharedPreferences` + Keystore) |
| **Refresh Token (7d)** | `HttpOnly` cookie (`saferoute_refresh_token`) + `XSRF-TOKEN` cookie (`withCredentials: true`) | Stored in `EncryptedTokenStore`; sent in JSON body (`/refresh`) or `X-Refresh-Token` header (`/sessions`) |
| **401 Auto-Refresh** | Axios response interceptor queue (`web/src/services/api.ts`) | Synchronized `OkHttp Authenticator` (`TokenRefreshAuthenticator` in `ApiClient.java`) |
| **Page/App Reload** | `initializeWebSession()` silently calls `POST /auth/refresh` on mount | `SplashActivity` checks `EncryptedTokenStore.hasSession()` and opens `ProfileActivity` |

---

## 4. Complete End-to-End User Workflows (A–G)

### Workflow A: User Login
1. **UI:** User enters email/mobile + password in `LoginPage.tsx` (Web) or `LoginActivity.java` (Android).
2. **Client API:** Calls `POST /api/v1/auth/login`.
3. **Backend:** `AuthController.login()` -> `AuthService.login()` rate-limits by HMAC identifier -> verifies BCrypt(12) hash against `users` -> requires `AccountStatus.ACTIVE` -> `RefreshTokenService.createSession()` inserts `user_devices` + `refresh_tokens` -> `JwtService.generateAccessToken()` signs JWT with `sid`.
4. **Response & Storage:** Web gets `accessToken` in `useAuthStore` + `HttpOnly` cookie; Android saves both tokens in `EncryptedTokenStore` and opens `ProfileActivity`.

### Workflow B: Add and Verify Emergency Contact
1. User submits contact form in `ContactsPage.tsx` / `AddEditContactActivity.java` -> `POST /api/v1/contacts`.
2. `EmergencyContactService.createContact()` locks `User FOR UPDATE`, verifies `activeCount < 10`, normalizes phone (`PhoneNumberNormalizer`), checks self-number/duplicates, and saves `UNVERIFIED` contact.
3. User clicks **Verify Phone** -> `POST /contacts/{id}/verify/send` -> `ContactVerificationService.sendOtp()` saves hashed 6-digit OTP in `contact_verifications`.
4. User enters OTP -> `POST /contacts/{id}/verify/confirm` -> `ContactVerificationService.confirmOtp()` marks contact `VERIFIED` (`sosEligible = true`).

### Workflow C: Calculate a Safe Route
1. User enters destination and clicks **Search** in `JourneyPage.tsx` / `JourneyActivity.java` -> `GET /api/v1/geocoding/search?q=...` -> `NominatimGeocodingService` (Redis Lua `1,050 ms` throttle) returns verified coordinates.
2. User clicks **Plan SafeRoute** -> `POST /api/v1/journeys` -> `JourneyService.planJourney()` -> `RoutingService.calculateAndScoreRoutes()`.
3. `GraphHopperRoutingAdapter` returns up to 3 `RouteCandidate`s (`foot`/`car`).
4. `RoutingService` queries `APPROVED`, unexpired rows in `safety_factor_observations` matching `%.3f,%.3f` route geohashes.
5. `SafetyScoreCalculator` scores segments (`Lighting 35% + Police 20% + Hospital 20% + PublicActivity 15% + CCTV 10%`; neutral `50.0` if missing) and ranks routes (`45% Safety + 35% Time + 20% Distance`), attaching disclaimers when confidence `<= 0`.
6. Routes are saved to `journeys` + `journey_routes` and drawn on `SafeRouteMap.tsx` / MapLibre `LineLayer`.

### Workflow D: Start and Monitor a Journey
1. User clicks **Start Journey** -> `POST /api/v1/journeys/{id}/start` (`PLANNED -> ACTIVE`).
2. Android starts `JourneyTrackingForegroundService` (every 8s) / Web starts `navigator.geolocation.watchPosition` (throttled >=5s) -> `POST /api/v1/journeys/{id}/locations`.
3. `JourneyService.ingestLocation()` calls `RouteDeviationDetector.evaluate()`: ignores `accuracy > 50m`, `age > 60s`, or `speed > 55 m/s`; triggers `RouteDeviationEvent (DETECTED)` after **3 consecutive readings > 75m** off-route and resets at `<= 65m`.
4. User clicks **Complete** -> `POST /api/v1/journeys/{id}/complete` -> marks `COMPLETED` and revokes any `ACTIVE` live shares.

### Workflow E: SOS Activation
1. User activates SOS in `SosPage.tsx` / `SosActivity.java` (with validated GPS if available, never fabricated coords) -> `POST /api/v1/sos/activate`.
2. `SosService.activateSos()`:
   - Inserts `sos_events` (`ACTIVE`).
   - If `journeyId` is set, creates a **90-day `IncidentEvidenceHold`** (`journeys.incident_hold = true`), blocking 24h GPS purging.
   - Queries all `isSosEligible()` contacts (ignoring `DO_NOT_DISTURB`) and dispatches via `SmsGatewayAdapter` / `EmailDeliveryAdapter` / `PushDeliveryAdapter` with unique `idempotencyKey`, writing `sos_notification_deliveries`.
3. Failed/unknown deliveries are retried automatically every 30s (`sosRetryJob`) or manually via `POST /sos/{id}/retry`.

### Workflow F: Live Location Sharing & Immediate Revocation
1. Owner creates share (`POST /journeys/{id}/shares`) for a contact with `consentStatus == ACCEPTED`.
2. Recipient opens `/share/:token` (`RecipientSharePage.tsx`) -> requests OTP (`POST /recipient-auth/challenge` via `RecipientOtpOutboxService`) -> verifies OTP (`POST /recipient-auth/activate`) -> receives recipient JWT (`aud=saferoute-recipient`).
3. Recipient fetches `POST /recipient/ws-ticket` and opens `/ws/recipient`. `JourneyService.ingestLocation()` pushes `LOCATION_UPDATE` frames through `RecipientWebSocketHandler`.
4. If owner clicks **Revoke Share** (`POST /shares/{id}/revoke`) or revokes contact consent (`POST /contacts/{id}/consent/revoke`), `RevocationBarrierService` increments `authVersion` + `RevocationWatermark`, closes local `TrackedRecipientSession`s, and fences any unacked edge/gateway nodes.

### Workflow G: Safety Observation Submission & Moderation
1. User submits report on `SafetyObservationsPage.tsx` -> `POST /api/v1/safety/observations` -> stored as `PENDING` (or `ADMIN` triggers `POST /ingest/pbf` -> `LocalOsmPbfSafetyImporter` inserts `OSM_PBF_LOCAL` rows as `PENDING`).
2. `MODERATOR`/`ADMIN` reviews pending queue (`GET /pending`) -> `POST /observations/{id}/review` (`APPROVED` or `REJECTED`).
3. Only `APPROVED`, unexpired observations are read by `RoutingService` during future route calculations.
