# 09 — Technical Glossary and Recommended Learning Roadmap

---

## 1. Technical Glossary (Beginner-Friendly)

| Term | Simple Meaning | Where Used in Women's SafeRoute |
|---|---|---|
| **REST API** | A URL-based messaging contract using HTTP (`GET`, `POST`, `PATCH`, `DELETE`) and JSON. | All Spring Boot `*Controller.java`, Axios `web/src/services/*`, Retrofit `android/.../network/*` |
| **JWT (JSON Web Token)** | A digitally signed pass proving who the user is without hitting login every request. | `JwtService`, `JwtAuthenticationFilter`, `useAuthStore`, `EncryptedTokenStore` |
| **Refresh Token Rotation** | Replacing a single-use long-lived token (`7 days`) on each refresh so stolen tokens are detected (`tokenFamilyId`). | `RefreshTokenService`, `RefreshCookieHelper`, `TokenRefreshAuthenticator` |
| **`HttpOnly` Cookie + XSRF** | Browser cookie unreadable by JavaScript (`HttpOnly`) paired with a readable `XSRF-TOKEN` header check to block CSRF/XSS. | `AuthController`, `RefreshCookieHelper`, `web/src/services/api.ts` |
| **BCrypt (Cost 12)** | Slow cryptographic password hash that protects stored passwords even if the database is leaked. | `SecurityConfig.passwordEncoder()`, `AuthService`, `DevAdminBootstrapRunner` |
| **HMAC-SHA256** | Keyed cryptographic hash used to store OTPs, activation tokens, and rate-limit identifiers safely. | `TokenHashService`, `OtpCryptoService`, `RateLimitService` |
| **AES-256-GCM** | Authenticated encryption used for OTPs waiting in `notification_outbox` and Android Keystore prefs. | `OtpCryptoService`, `DevLocalAuditKmsClient`, `EncryptedTokenStore` |
| **PostGIS (`geography`)** | PostgreSQL extension for Earth-surface spatial coordinates (`Point`, `LineString`) and GIST spatial indexes. | `V4` migration, `safety_factor_observations`, `journeys`, `location_updates` |
| **Flyway** | Versioned SQL migration runner (`V1`–`V7`) that keeps database schemas identical everywhere. | `backend/src/main/resources/db/migration/` |
| **Redis Lua Script** | Atomic multi-step script executed inside Redis so concurrent servers never race. | `RateLimitService`, `NominatimGeocodingService` (`1,050 ms` global throttle) |
| **GraphHopper** | Self-hosted open-source routing engine computing walking/driving paths from `.osm.pbf` road data. | `GraphHopperRoutingAdapter`, `infrastructure/graphhopper/` |
| **Nominatim & Overpass** | Free OpenStreetMap services for place search (`Nominatim`) and optional POI queries (`Overpass`). | `NominatimGeocodingService`, `SafetyObservationService` |
| **OSM PBF** | Compressed binary OpenStreetMap extract (`india-region.osm.pbf`) read locally for routing and safety features. | `LocalOsmPbfSafetyImporter`, `scripts/import-india-osm.sh` |
| **MapLibre GL** | Free open-source vector map renderer displaying routes and markers in Web and Android. | `SafeRouteMap.tsx`, `JourneyActivity.java` |
| **Hysteresis (`75m` / `65m`)** | Using separate trigger (`> 75 m`) and reset (`<= 65 m`) thresholds so GPS jitter near the boundary doesn't flicker alerts. | `RouteDeviationDetector.java` |
| **ShedLock** | Database lock table (`shedlock`) ensuring scheduled jobs (`gpsRetentionPurgeJob`, `sosRetryJob`) run on only one server at a time. | `ShedLockConfig`, `GpsRetentionService`, `SosService` |
| **Transactional Outbox** | Saving an SMS job to DB (`notification_outbox`) before calling external APIs so crashes never lose OTP dispatches. | `RecipientOtpOutboxService`, `NotificationOutbox` |
| **Pessimistic Lock (`FOR UPDATE`)** | Database row lock preventing two simultaneous requests from modifying the same user/contact/watermark at once. | `UserRepository`, `EmergencyContactRepository`, `RevocationWatermarkRepository` |
| **WebSocket (`WSS`)** | Persistent two-way connection pushing live GPS coordinates to authorized recipients without polling. | `RecipientWebSocketHandler`, `RecipientSharePage.tsx` |
| **Foreground Service** | Android background component showing a persistent notification so GPS tracking survives screen lock. | `JourneyTrackingForegroundService.java` |

---

## 2. Recommended 10-Stage Learning Sequence

Follow these stages in order—each builds directly on the previous one:

1. **Understand Project Structure:** Read [00_COMPLETE_PROJECT_OVERVIEW.md](file:///Users/mohithrajs/Documents/My%20Projects/Womens-SafeRoute/artifacts/final/project-learning-guide/00_COMPLETE_PROJECT_OVERVIEW.md) and root `docker-compose.yml` + `README.md`.
2. **Backend Fundamentals:** Open `SafeRouteApplication.java`, `common/dto/ApiResponse.java`, `common/exception/GlobalExceptionHandler.java`, and `common/config/SecurityConfig.java`.
3. **Authentication & Sessions:** Study `auth/` (`AuthController` -> `AuthService` -> `JwtService` -> `JwtAuthenticationFilter` -> `RefreshTokenService`) and `users/`.
4. **Database & Migrations:** Read `V1` through `V7` in `backend/src/main/resources/db/migration/` alongside [06_DATABASE_AND_INFRASTRUCTURE.md](file:///Users/mohithrajs/Documents/My%20Projects/Womens-SafeRoute/artifacts/final/project-learning-guide/06_DATABASE_AND_INFRASTRUCTURE.md).
5. **Routing & Safety Scoring:** Study `NominatimGeocodingService`, `GraphHopperRoutingAdapter`, `RoutingService`, `SafetyScoreCalculator`, and `LocalOsmPbfSafetyImporter`.
6. **Website Frontend:** Trace `web/src/main.tsx` -> `App.tsx` -> `ProtectedRoute.tsx` -> `services/api.ts` -> `JourneyPage.tsx` -> `SafeRouteMap.tsx`.
7. **Android Application:** Trace `AndroidManifest.xml` -> `SplashActivity` -> `EncryptedTokenStore` -> `ApiClient` -> `JourneyActivity` -> `JourneyTrackingForegroundService`.
8. **Cross-App Connections:** Read [05_FRONTEND_ANDROID_BACKEND_CONNECTION.md](file:///Users/mohithrajs/Documents/My%20Projects/Womens-SafeRoute/artifacts/final/project-learning-guide/05_FRONTEND_ANDROID_BACKEND_CONNECTION.md) and match Web/Android calls to Spring controllers.
9. **SOS & Live Location Sharing:** Study `SosService`, `IncidentEvidenceHold`, `RecipientOtpOutboxService`, `RecipientWebSocketHandler`, and `RevocationBarrierService`.
10. **Deployment, Infrastructure & Tests:** Review `docker-compose.staging.yml`, `web/nginx.conf`, `ProductionConfigurationValidator`, `scripts/`, and the test suites in [07_TESTING_AND_SOFTWARE_CONCEPTS.md](file:///Users/mohithrajs/Documents/My%20Projects/Womens-SafeRoute/artifacts/final/project-learning-guide/07_TESTING_AND_SOFTWARE_CONCEPTS.md).
