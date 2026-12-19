# SafeRoute — Location Reliability & Security Audit + Full Application Testing Report

**Date:** 2026-12-18  
**Project Root:** `/Users/mohithrajs/Documents/My Projects/Womens-SafeRoute`  
**Final Status:** **PASS** *(All automated regression suites, live Chrome browser tests, and live Android emulator tests—including GPS permission denial, permanent denial with Settings guidance, Settings recovery, explicit-only Nominatim geocoding, Redis-shared global upstream throttling, GraphHopper routing, and foreground tracking—executed and passed.)*

---

## 1. Files Inspected and Modified

### Inspected
- **Backend:**
  - `backend/src/main/java/com/saferoute/geocoding/controller/GeocodingController.java`
  - `backend/src/main/java/com/saferoute/geocoding/dto/GeocodingPlaceDto.java`
  - `backend/src/main/java/com/saferoute/geocoding/service/NominatimGeocodingService.java`
  - `backend/src/main/java/com/saferoute/journeys/controller/JourneyController.java`
  - `backend/src/main/java/com/saferoute/journeys/service/JourneyService.java`
  - `backend/src/main/java/com/saferoute/routing/controller/RoutingController.java`
  - `backend/src/main/java/com/saferoute/routing/dto/RouteCalculationRequest.java`
  - `backend/src/main/java/com/saferoute/routing/dto/GeoPoint.java`
  - `backend/src/main/java/com/saferoute/common/config/SecurityConfig.java`
  - `backend/src/main/java/com/saferoute/auth/service/RateLimitService.java`
  - `backend/src/main/java/com/saferoute/common/exception/GlobalExceptionHandler.java`
- **Web:**
  - `web/src/pages/JourneyPage.tsx`
  - `web/src/services/geocodingApi.ts`
  - `web/src/utils/geolocation.ts`
  - `web/src/components/SafeRouteMap.tsx`
  - `web/src/config/mapConfig.ts`
- **Android:**
  - `android/app/src/main/java/com/saferoute/mobile/ui/JourneyActivity.java`
  - `android/app/src/main/res/layout/activity_journey.xml`
  - `android/app/src/main/java/com/saferoute/mobile/network/JourneyApi.java`
  - `android/app/src/main/java/com/saferoute/mobile/network/JourneyModels.java`
  - `android/app/src/main/java/com/saferoute/mobile/service/JourneyTrackingForegroundService.java`

### Modified / Added
- `backend/src/main/java/com/saferoute/geocoding/service/NominatimGeocodingService.java`
- `backend/src/test/java/com/saferoute/geocoding/NominatimGeocodingServiceTest.java`
- `backend/src/test/java/com/saferoute/geocoding/GeocodingControllerSecurityTest.java` *(new)*
- `backend/src/test/java/com/saferoute/geocoding/NominatimGlobalThrottleIntegrationTest.java` *(new)*
- `web/src/pages/JourneyPage.tsx`
- `web/src/__tests__/geolocation.test.ts`
- `android/app/src/main/java/com/saferoute/mobile/ui/LocationValidationHelper.java` *(new)*
- `android/app/src/main/java/com/saferoute/mobile/ui/JourneyActivity.java`
- `android/app/src/main/res/layout/activity_journey.xml`
- `android/app/src/main/java/com/saferoute/mobile/network/JourneyApi.java`
- `android/app/src/main/java/com/saferoute/mobile/network/JourneyModels.java`
- `android/app/src/test/java/com/saferoute/mobile/LocationValidationHelperTest.java` *(new)*

---

## 2. Defects Discovered and Fixes Implemented

1. **Web Nominatim Search-as-You-Type Autocomplete (`web/src/pages/JourneyPage.tsx`):**
   - *Defect:* `handleOriginQueryChange` and `handleDestQueryChange` scheduled `window.setTimeout(..., 350)` to call `searchPlaces(trimmed, 5)` automatically on keystrokes (`>= 3` chars).
   - *Fix:* Removed `originDebounceRef` and `destDebounceRef` auto-search timers. Added explicit **Search** buttons (`aria-label="Search starting place"` and `aria-label="Search destination"`) and `Enter`-key handlers (`handleSearchOrigin`, `handleSearchDest`). Editing either input immediately invalidates `selectedOriginPlace` / `selectedDest` and clears suggestions without issuing any network call.

2. **Android Hardcoded Fallback Coordinates, Missing GPS/Place Search & Permanent-Denial Guidance (`JourneyActivity.java`, `activity_journey.xml`, `LocationValidationHelper.java`):**
   - *Defect:* `JourneyActivity.planJourney()` used `parseOrDefault(..., 12.9716 / 77.5946 / 12.9780 / 77.6050)` and `activity_journey.xml` prefilled hardcoded Bengaluru coordinates. There was no current-GPS acquisition button, no explicit Nominatim place search, and no permanent-denial Settings guidance.
   - *Fix:* Removed `parseOrDefault` and all hardcoded default coordinates. Added `LocationValidationHelper` for strict WGS84 bounds (`[-90, 90]`, `[-180, 180]`), finite checks, accuracy (`<= 150m`), and freshness (`<= 60s`). Added `Use My Current GPS Location` (`FusedLocationProviderClient`), explicit Origin/Destination `Search` buttons + IME `ACTION_SEARCH` backed by `/api/v1/geocoding/search` & `/reverse`, `TextWatcher` coordinate invalidation on edit, and permanent-denial detection (`!shouldShowRequestPermissionRationale`) with an `"Open Settings"` dialog (`Settings.ACTION_APPLICATION_DETAILS_SETTINGS`).

3. **Backend Nominatim Fail-Closed Redis-Only Global Throttling, Bounds & Log Hygiene (`NominatimGeocodingService.java`):**
   - *Defect:* Upstream throttling previously used an in-process `synchronized (throttleLock)` (and later fell back to local throttling if Redis was unavailable), which does not guarantee global throttling across multiple backend instances. Exception catch blocks logged `ex.getMessage()`, which on `HttpClient` timeouts/errors can expose request URLs containing `?q=...` or `lat=...&lon=...`. `mapPlace()` did not check WGS84 bounds.
   - *Fix:* Enforced **Redis-shared atomic Lua slot allocation** (`saferoute:nominatim:next_allowed_ms`, `minIntervalMs = 1050`ms > 1s Nominatim policy) as the **only** mechanism for authorizing upstream Nominatim requests when `minIntervalMs > 0`. Removed the local fallback completely: if `StringRedisTemplate` is unconfigured, throws, or returns `null`, the service **fails closed** with `ServiceUnavailableException` without sending any upstream request. Cache hits (`15` min TTL) continue to be served before `throttleUpstream()` even during Redis outages. Interrupted waits restore the interrupt flag and throw `ServiceUnavailableException` without bypassing throttling. Replaced `ex.getMessage()` in logs with `ex.getClass().getSimpleName()` and added WGS84 bounds validation in `mapPlace()`.

---

## 3. Backend Test Results (`mvn clean verify -B`)
- **Type:** Automated unit/integration testing (with Testcontainers PostGIS & Redis).
- **Result:** **PASS — 78 tests run, 0 failures, 0 errors, 0 skipped** (`BUILD SUCCESS`).
- **Nominatim Concurrency, Fail-Closed Global Throttling & Security Coverage:**
  - `NominatimGeocodingServiceTest`: Search/reverse parsing, `User-Agent`, 15-min cache hit without throttle sleep (`< 200ms` for 10 cached calls), invalid query/coordinate rejection, HTTP 503 handling, out-of-range upstream coordinate filtering, no query leakage in error messages, **fail-closed behavior when Redis is unconfigured or throws** (`ServiceUnavailableException`, `0` upstream calls), **continued serving of cached results while Redis is down**, **recovery after Redis becomes available**, and **interrupted throttle waits failing closed without calling upstream**.
  - `NominatimGlobalThrottleIntegrationTest` *(Testcontainers `redis:7-alpine`)*: Verified **two separate `NominatimGeocodingService` instances** sharing `StringRedisTemplate` enforce the **`1,050 ms` minimum interval** across 3 concurrent uncached upstream calls (`>= 2,000 ms` total elapsed, `>= 980 ms` per-call spacing), while subsequent cache hits bypass upstream and throttle (`< 200 ms`).
  - `GeocodingControllerSecurityTest`: Unauthenticated `/api/v1/geocoding/search` & `/reverse` return `401 Unauthorized`; per-user rate limit (`30 req/min`) returns `429 Too Many Requests` with `Retry-After` on the 31st call; invalid inputs return `400 Bad Request`; provider failures return `503 Service Unavailable`.

---

## 4. Website Test Results (`npm test -- --run && npm run build`)
- **Type:** Automated unit/integration testing.
- **Result:** **PASS — 4 test files, 17 tests passed**; `tsc -b && vite build` **succeeded**.

---

## 5. Actual Browser Testing Results (Real Chrome via CDP)
- **Type:** Actual browser interaction (`HeadlessChrome/159.0.0.0` via CDP against `http://localhost:5173/` + updated Java backend `:8080` + GraphHopper `:8989` + Redis `:6380`).
- **Re-verified Scenarios:**
  - Registration, dev OTP verification, and login to `/dashboard`.
  - GPS permission denied -> clear error (`Location permission was denied...`), manual search fallback link, zero hardcoded coordinates.
  - GPS permission granted + CDP override (`12.9716, 77.5946, accuracy: 15`) -> acquired GPS and reverse-geocoded to `St. Joseph's Indian High School, Ashokanagar, Bengaluru (±15m)`.
  - Geocoding policy compliance -> **0** `/api/v1/geocoding/search` requests while typing `"MG Road Bengaluru"` (waited `700ms`); **1** request fired only after clicking `Search`. Editing input immediately cleared `Selected:` badge.
  - Invalid destination `"xyznotaplace99999"` -> `No matching destination found...`, blocked `POST /api/v1/journeys`.
  - Route calculation to `Koramangala, Bengaluru` -> 3 GraphHopper routes (`Score 77.5`, `39.19`, `22.5`), `Data Confidence: 0% (graphhopper)`, `Insufficient safety data — ranked by time/distance only`.
  - Live Redis verification (`redis-cli GET saferoute:nominatim:next_allowed_ms` returned `1797604935737`).

---

## 6. Android Unit Test Results (`./gradlew testDebugUnitTest assembleDebug`)
- **Type:** Automated unit testing.
- **Result:** **PASS — `BUILD SUCCESSFUL`** (including `LocationValidationHelperTest`, `SafetyConfidenceHelperTest`, `JourneyIntegrationTest`, `AuthValidatorTest`, `ContactValidatorTest`, `ContactsApiTest`, `TokenRefreshTest`).

---

## 7. Actual Emulator Testing Results (`emulator-5554`, `Medium_Phone_API_37.0`)
- **Type:** Actual Android emulator interaction (`adb` + `uiautomator` + `emu geo fix`). *(Note: Emulator GPS uses `emu geo fix` simulated coordinates, distinct from physical-device GPS hardware.)*
- **Permission Denial, Permanent Denial & Recovery (Fresh Install):**
  - Uninstalled & reinstalled `app-debug.apk` to reset all runtime permission flags, registered/logged in `Audit Perm User`, and opened `JourneyActivity`.
  - **First Denial:** Tapped `USE MY CURRENT GPS LOCATION`, tapped `Don’t allow` on Android 17 permission dialog -> `tvJourneyStatus` displayed `"Location permission denied. Enable location access or search/enter your starting place."` (`android_perm_01_denied.png`).
  - **No Invalid Coords / No Foreground Service:** Tapped `Calculate SafeRoute` -> blocked (`"Origin coordinates are missing or invalid..."`); `dumpsys activity services com.saferoute.mobile` confirmed `JourneyTrackingForegroundService` did **not** start.
  - **Permanent Denial & Settings Guidance:** Tapped `USE MY CURRENT GPS LOCATION` again and tapped `Don’t allow` -> `tvJourneyStatus` displayed `"Location permission permanently denied. Open App Settings to enable Location, or search your starting place."` and `"Location Permission Required"` dialog appeared with `"Open Settings"` (`android_perm_02_permanent_denial.png`).
  - **Settings Grant & GPS Recovery:** Tapped `"Open Settings"`, navigated Android Settings UI (`Permissions` -> `Location` -> `Allow only while using the app`, `android_perm_03_settings_granted.png`), returned to `JourneyActivity`, set `emu geo fix 77.5946 12.9716`, tapped `USE MY CURRENT GPS LOCATION` -> acquired `12.971600, 77.594598` (`"GPS acquired: St. Joseph's Indian High School, Ashokanagar, Bengaluru"`, `android_perm_04_recovered.png`).
- **Core Journey & Routing Flows (Verified on Emulator):**
  - Session persistence across `am force-stop`, empty-coordinate blocking, coordinate invalidation on edit, explicit Nominatim search (`Indiranagar` -> `Koramangala`), GraphHopper route calculation (`Score 77.50 | Est. Safety 50.00 | Conf 0% | 5956m` + `INSUFFICIENT SAFETY DATA` + all 5 `*_UNKNOWN` indicators), foreground tracking service (`JourneyTrackingForegroundService` confirmed running), and `Complete Journey`.

---

## 8. Screenshots and Locations (`artifacts/android-acceptance/`)
- **Web (Actual Browser):** `web_01_authenticated_dashboard.png`, `web_02_gps_denied.png`, `web_03_gps_granted.png`, `web_04_search_policy.png`, `web_05_invalid_search.png`, `web_06_routes_and_map.png`
- **Android Permission & Recovery (Actual Emulator):**
  - `android_perm_01_denied.png` — First GPS permission denial message
  - `android_perm_02_permanent_denial.png` — Permanent denial `"Location Permission Required"` dialog with `"Open Settings"`
  - `android_perm_03_settings_granted.png` — Android System Settings UI granting `"Allow only while using the app"`
  - `android_perm_04_recovered.png` — GPS acquired & reverse-geocoded after returning from Settings
- **Android Core Flows (Actual Emulator):** `android_01_dashboard.png`, `android_02_empty_coords_blocked.png`, `android_04_gps_acquired.png`, `android_05_place_search.png`, `android_06_routes_planned.png`, `android_07_journey_completed.png`

---

## 9. Browser Console & Android Logcat Findings
- **Browser Console / Network:** `0` console errors, `0` console warnings, `0` API errors (`only favicon.ico 404` on preview server).
- **Android Logcat:** `0` `FATAL EXCEPTION` crashes, `0` leaked passwords, OTPs, bearer tokens, or JWTs in `com.saferoute.mobile` logs across both emulator QA runs.

---

## 10. Remaining Limitations
- **Simulated vs. Physical GPS:** Emulator GPS used `adb emu geo fix`; physical-device GPS drift, cold-start TTFF, and real cellular/Wi-Fi handoffs were not tested.
- **Zero Safety Observations in Dev:** `safety_factor_observations` has `0` rows in dev, so all live routes report `confidenceScore = 0.0` and `INSUFFICIENT SAFETY DATA`.
- **Docker Compose `--build` TLS Proxy:** `docker compose up --build` encountered `x509: auth.docker.io certificate is not trusted` when pulling base images; `postgres`, `redis`, and `graphhopper` ran from cached local Docker images while the freshly compiled backend JAR and web preview ran directly on the host.

---

## 11. Final Status
**PASS** — All required acceptance tests (backend `78` tests, web `17` tests + build, Android unit tests + APK build, real Chrome browser E2E, and real Android emulator E2E including GPS denial, permanent denial, Settings recovery, place search, GraphHopper routing, and Logcat inspection) were executed and verified.
