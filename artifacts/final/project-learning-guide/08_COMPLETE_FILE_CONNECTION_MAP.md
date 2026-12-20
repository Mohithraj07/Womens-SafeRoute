# 08 — Complete File Connection Map & Feature Tracing Guide

This guide visualizes how all files across **Backend**, **Website**, **Android**, **Database**, and **External Services** connect, provides a **Feature-to-File Mapping Table**, and teaches you how to trace any feature yourself in VS Code.

---

## 1. Eight Dependency & Connection Diagrams

### Diagram 1: Backend Package Relationships
*How to read:* Arrows show which module calls another module's services or repositories.
```mermaid
flowchart LR
    common["common (Security, Exceptions)"] --> auth["auth"]
    common --> location["location"]
    auth --> users["users"]
    contacts["contacts"] --> users
    contacts --> notifications["notifications"]
    contacts --> location
    journeys["journeys"] --> routing["routing"]
    journeys --> incidents["incidents"]
    journeys --> location
    journeys --> audit["audit"]
    routing --> safety["safety"]
    sos["sos"] --> contacts
    sos --> incidents
    sos --> notifications
    location --> audit
    location --> notifications
```

### Diagram 2: Frontend Component & Service Relationships
```mermaid
flowchart TD
    Main["main.tsx"] --> App["App.tsx"]
    App --> Guard["ProtectedRoute.tsx"]
    Guard --> Shell["AppShell.tsx"]
    Shell --> Pages["pages/* (17 screens)"]
    Pages --> Map["SafeRouteMap.tsx"]
    Pages --> Store["useAuthStore / useAppStore"]
    Pages --> Utils["geolocation / contactValidation / safetyConfidence"]
    Pages --> Services["services/* (api, geocoding, journeys, safety, sos)"]
    Services --> Store
```

### Diagram 3: Android Component Relationships
```mermaid
flowchart TD
    Splash["SplashActivity"] --> Main["MainActivity"]
    Splash --> Profile["ProfileActivity"]
    Main --> Login["LoginActivity"]
    Login --> Profile
    Profile --> Contacts["ContactsActivity / Detail / AddEdit"]
    Profile --> Journey["JourneyActivity / History"]
    Profile --> Sos["SosActivity"]
    Profile --> Sessions["SessionsActivity / Settings"]
    Journey --> FGS["JourneyTrackingForegroundService"]
    Contacts & Journey & Sos & Login & FGS --> ApiClient["ApiClient + Retrofit APIs"]
    ApiClient --> Keystore["EncryptedTokenStore"]
```

### Diagram 4: Frontend-to-Backend Communication
```mermaid
flowchart LR
    WebPages["React Pages"] --> ApiClients["Axios (api.ts, journeysApi.ts, sosApi.ts, safetyApi.ts, geocodingApi.ts)"]
    WSClient["RecipientSharePage.tsx"] -->|WSS /ws/recipient| WSHandler["RecipientWebSocketHandler"]
    ApiClients -->|HTTPS /api/v1/* + Bearer + Cookies| Controllers["Spring Controllers (Auth, User, Contact, Geocoding, Journey, Safety, Sos)"]
```

### Diagram 5: Android-to-Backend Communication
```mermaid
flowchart LR
    Activities["Android Activities + ForegroundService"] --> Retrofit["Retrofit (AuthApi, ContactsApi, JourneyApi, SosApi, HealthApi)"]
    Retrofit --> OkHttp["ApiClient + TokenRefreshAuthenticator"]
    OkHttp -->|HTTPS /api/v1/* + Bearer JWT| Controllers["Spring Controllers"]
```

### Diagram 6: Backend-to-Database Communication
```mermaid
flowchart LR
    Services["Spring @Service Layer"] --> Repos["Spring Data JPA Repositories"]
    Repos --> Hibernate["Hibernate + Hibernate Spatial"]
    Hibernate --> Hikari["HikariCP Pool"]
    Hikari -->|SQL + PostGIS| PG["PostgreSQL 16 + PostGIS 3.4"]
    Services -->|Lua / Cache| Redis["Redis 7"]
```

### Diagram 7: Backend-to-External-Services Communication
```mermaid
flowchart LR
    Nom["NominatimGeocodingService"] -->|HTTP /search /reverse| Nominatim["OSM Nominatim"]
    GH["GraphHopperRoutingAdapter"] -->|HTTP /route /health| GraphHopper["GraphHopper (:8989)"]
    Saf["SafetyObservationService"] -->|HTTP optional| Overpass["OSM Overpass"]
    Pbf["LocalOsmPbfSafetyImporter"] -->|Read-Only Stream| PBF["india-region.osm.pbf"]
    Adapters["HttpSms / WebhookEmail / FcmPush / HttpKms"] -->|HTTPS| Ext["External Providers (or Dev Mocks)"]
```

### Diagram 8: Complete System Architecture
```mermaid
flowchart TB
    Web["React + TS Web (:5173 / Nginx :80)"] -->|REST + WS| BE["Java 21 Spring Boot (:8080)"]
    Android["Native Java Android"] -->|REST| BE
    Web & Android -->|Vector Tiles| OFM["OpenFreeMap"]
    BE --> PG["PostgreSQL 16 + PostGIS 3.4"]
    BE --> Redis["Redis 7"]
    BE --> GH["GraphHopper (:8989)"]
    BE --> Ext["Nominatim / SMS / Email / FCM / KMS"]
```

---

## 2. Complete Feature-to-File Mapping Table

| Application Feature | Website Files | Android Files | Backend Files | Database Tables | External Components |
|---|---|---|---|---|---|
| **Registration, OTP & Login** | `RegisterPage.tsx`, `VerifyOtpPage.tsx`, `LoginPage.tsx`, `api.ts`, `useAuthStore.ts` | `RegisterActivity`, `VerifyOtpActivity`, `LoginActivity`, `EncryptedTokenStore`, `AuthApi` | `AuthController`, `AuthService`, `OtpService`, `JwtService`, `RefreshTokenService` | `users`, `roles`, `user_roles`, `otp_verifications`, `refresh_tokens`, `user_devices` | `OtpProvider` (Dev Mock / HTTP SMS) |
| **Profile & Sessions** | `ProfilePage.tsx`, `SessionsPage.tsx`, `api.ts` | `ProfileActivity`, `SessionsActivity`, `SettingsActivity`, `AuthApi` | `UserController`, `UserService`, `RefreshTokenService` | `users`, `refresh_tokens`, `user_devices` | — |
| **Emergency Contacts & Consent** | `ContactsPage.tsx`, `RespondInvitationPage.tsx`, `contactValidation.ts`, `api.ts` | `ContactsActivity`, `AddEditContactActivity`, `ContactDetailActivity`, `RespondInvitationActivity`, `ContactsApi` | `ContactController`, `EmergencyContactService`, `ContactVerificationService`, `ContactInvitationService` | `emergency_contacts`, `contact_verifications`, `contact_invitations`, `notification_dispatch_logs` | `NotificationDispatchService` (Dev Mock) |
| **Place Search (Geocoding)** | `JourneyPage.tsx`, `geocodingApi.ts` | `JourneyActivity`, `JourneyApi` | `GeocodingController`, `NominatimGeocodingService` | — | Redis (Lua 1,050ms throttle) + OSM Nominatim |
| **Safe Route Calculation** | `JourneyPage.tsx`, `SafeRouteMap.tsx`, `safetyConfidence.ts`, `journeysApi.ts` | `JourneyActivity`, `SafetyConfidenceHelper`, `JourneyApi` | `RoutingController`, `RoutingService`, `GraphHopperRoutingAdapter`, `SafetyScoreCalculator` | `safety_factor_observations` | GraphHopper (`:8989`), OpenFreeMap |
| **Journey Tracking & Deviation** | `JourneyPage.tsx`, `JourneyHistoryPage.tsx`, `geolocation.ts`, `journeysApi.ts` | `JourneyActivity`, `JourneyHistoryActivity`, `JourneyTrackingForegroundService`, `LocationValidationHelper` | `JourneyController`, `JourneyService`, `RouteDeviationDetector`, `GpsRetentionService` | `journeys`, `journey_routes`, `location_updates`, `route_deviation_events`, `incident_evidence_holds` | Redis (`journey:latest:{id}`) |
| **SOS & Helplines** | `SosPage.tsx`, `NotificationsPage.tsx`, `sosApi.ts` | `SosActivity`, `SosApi` | `SosController`, `SosService`, `EmailDeliveryAdapter`, `PushDeliveryAdapter`, `SmsGatewayAdapter` | `sos_events`, `sos_notification_deliveries`, `user_push_tokens`, `incident_evidence_holds` | SMS / Email / FCM Adapters (or Dev Mocks) |
| **Live Location Sharing** | `JourneyPage.tsx`, `RecipientSharePage.tsx`, `journeysApi.ts` | *(Not implemented on Android)* | `RecipientAuthController`, `RecipientJourneyController`, `RecipientOtpOutboxService`, `RecipientWsTicketService`, `RecipientWebSocketHandler`, `RevocationBarrierService` | `location_shares`, `location_share_activation_tokens`, `recipient_access_sessions`, `notification_outbox`, `recipient_ws_tickets`, `revocation_*`, `ws_*_leases` | Network Fencing Control Plane (or Local Dev) |
| **Safety Observations & PBF** | `SafetyObservationsPage.tsx`, `safetyApi.ts` | *(Not implemented on Android)* | `SafetyObservationController`, `SafetyObservationService`, `LocalOsmPbfSafetyImporter` | `safety_factor_observations`, `safety_import_runs` | `india-region.osm.pbf` (local) / Overpass API (optional) |
| **Audit & KMS** | *(Admin API only)* | *(Admin API only)* | `AuditAdminController`, `AuditPseudonymizationService`, `AuditKmsClient` | `recipient_access_audit_logs`, `audit_pseudonym_keys`, `audit_pseudonym_access_logs` | External HTTP KMS (or Dev Local KMS) |

---

## 3. How to Trace Any Feature Yourself in VS Code

Suppose you want to trace **SOS Activation** from button click to database:

1. **Find the Website Screen:** Press `Cmd+P` -> type `SosPage.tsx`.
2. **Find the Click Handler:** Search (`Cmd+F`) inside `SosPage.tsx` for `activateSos` to see GPS check + button submit.
3. **Identify the API Call:** `Cmd+Click` (Go to Definition) on `activateSos` -> jumps to `web/src/services/sosApi.ts` -> shows `POST /sos/activate` (prefixed by `/api/v1` in `api.ts`).
4. **Find the Backend Endpoint:** Press `Cmd+Shift+F` (Project-wide search) for `"/sos"` or `"activate"` in `backend/` -> opens `SosController.java` (`@PostMapping("/api/v1/sos/activate")`).
5. **Trace the Service:** `Cmd+Click` `sosService.activateSos(...)` -> opens `SosService.java` -> see `IncidentEvidenceHold`, `EmergencyContactRepository`, and `SmsGatewayAdapter`/`EmailDeliveryAdapter`/`PushDeliveryAdapter`.
6. **Find the Database Table:** Look at `@Table(name = "sos_events")` on `SosEvent.java` or search `sos_events` in `backend/src/main/resources/db/migration/V6__*.sql`.
7. **Find the Android Equivalent:** `Cmd+Shift+F` for `sos/activate` in `android/` -> opens `SosApi.java` -> right-click `activateSos` -> **Find All References** -> jumps straight to `SosActivity.java`!
