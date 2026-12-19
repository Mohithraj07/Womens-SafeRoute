# SafeRoute — Android Emulator End-to-End Acceptance Report

**Date:** 2026-12-12  
**Project Root:** `/Users/mohithrajs/Documents/My Projects/Womens-SafeRoute`  
**Android Package:** `com.saferoute.mobile`  
**API Base URL:** `http://10.0.2.2:8080/api/v1/`

---

## 1. Emulator & Environment Details
- **Emulator:** `emulator-5554` (`sdk_gphone64_arm64`, Android `17`, `sys.boot_completed=1`)
- **Host JDK:** OpenJDK `21.0.12.1` LTS
- **Docker Services:** `womens-saferoute-postgres-1` (Healthy), `womens-saferoute-redis-1` (Healthy), `womens-saferoute-graphhopper-1` (Healthy), `womens-saferoute-backend-1` (Healthy, `UP`), `womens-saferoute-web-1` (Running)

## 2. APK Build & Installation
- **Command:** `ANDROID_HOME=$HOME/Library/Android/sdk ./android/gradlew -p android clean testDebugUnitTest assembleDebug --offline --no-daemon`
- **Result:** `BUILD SUCCESSFUL` (`app-debug.apk`, 49 MB)
- **Install:** `adb -s emulator-5554 install -r android/app/build/outputs/apk/debug/app-debug.apk` → `Success`

## 3. Feature & Screen Classification

| Feature / Screen | Classification | Evidence & Notes |
| :--- | :--- | :--- |
| **Unauthenticated Home (`MainActivity`)** | **PASS** | Displays `Backend: UP (womens-saferoute-backend v0.1.0-SNAPSHOT)`, `Sign In / Account`, and `Emergency Call 112`. |
| **Registration (`RegisterActivity`)** | **PASS** | Empty-form validation (`Full name must be at least 2 characters`) and synthetic registration (`POST /api/v1/auth/register`) succeeded. |
| **OTP Verification (`VerifyOtpActivity`)** | **PASS** | Empty OTP validation (`Enter a 6-digit OTP`), dev OTP extraction from `tvDevOtp`, and `Verify Code` (`POST /api/v1/auth/verify-otp`) succeeded. |
| **Login (`LoginActivity`)** | **PASS** | Unverified account rejected (`Account verification required before login`); verified login succeeded (`01_login.png`). |
| **Profile / Dashboard (`ProfileActivity`)** | **PASS** | Displays user name, verified mobile, status `ACTIVE`, roles `[USER]`, profile/password forms, and navigation buttons (`02_dashboard.png`). |
| **Session Persistence & `SessionsActivity`** | **PASS** | Force-stop + relaunch preserved authenticated session via `EncryptedTokenStore`; `SessionsActivity` listed `Google sdk_gphone64_arm64 (ANDROID) [Current]`. |
| **Logout** | **PASS** | `Logout` cleared session and returned to `Sign In to SafeRoute`. |
| **Emergency Contacts (`ContactsActivity`, `AddEditContactActivity`, `ContactDetailActivity`, `RespondInvitationActivity`)** | **PASS** | Invalid phone rejected; valid `+91` contact added (`03_contacts.png`); contact OTP verified (`SOS Eligible: Yes`); dev consent invitation accepted (`Live Sharing Eligible: Yes`) and revoked (`Live Sharing Eligible: No`). |
| **Journey Planning & Map (`JourneyActivity`)** | **PASS** | Bengaluru `12.9716, 77.5946` → `12.9352, 77.6245` (`foot`) returned 3 GraphHopper routes (`Top Route (1 of 3): Score 77.50 \| Est. Safety 50.00 \| Conf 0% \| 6539m`) (`04_journey_planning.png`, `05_route_alternatives_zero_confidence.png`). |
| **Zero-Confidence Safety Warning** | **PASS** | Displays `INSUFFICIENT SAFETY DATA: Ranked by time/distance only on neutral 50.0 baseline; not verified safe.` and all 5 `*_UNKNOWN` missing indicators. |
| **Active Journey & Foreground Tracking** | **PASS** | Granting `ACCESS_FINE_LOCATION` started `JourneyTrackingForegroundService` (`dumpsys activity services` confirmed `True`); `emu geo fix` sent; `Complete Journey` transitioned to `COMPLETED` and stopped the service (`06_active_journey.png`). |
| **SOS Evidence Hold (`btnSosHold`)** | **PASS** | Placed `SOS Evidence Hold placed.` on active journey (`07_sos_hold.png`). |
| **Location Permission Denial** | **PASS** | Denying `ACCESS_FINE_LOCATION` displayed `Fine location permission denied; live tracking not started.` without crashing. |
| **Backend Unavailable Handling** | **PASS** | Stopping `womens-saferoute-backend-1` and tapping `Calculate SafeRoute` displayed `Network error: Failed to connect to /10.0.2.2:8080`; backend restored and healthy. |
| **Security & Logcat Secret Scan** | **PASS** | `adb logcat -d` showed zero passwords, OTPs, JWTs, or refresh tokens logged by `com.saferoute.mobile` (18 keyword hits were Gboard `PasswordIme` IME focus logs). |
| **Splash Screen / Journey History / Settings** | **NOT IMPLEMENTED** | No separate `SplashActivity`, `JourneyHistoryActivity`, or `SettingsActivity` exists in `AndroidManifest.xml`. |
| **Route Deviation 3-Reading Threshold (Live GPS)** | **PARTIAL** | Thresholds (`75m`, `3 readings`, `<=50m` accuracy, `<=60s` age, `<=65m` reset) are verified in backend `RouteDeviationDetectorTest`; multi-step live off-route GPS drift was not scripted on emulator in this run. |
| **Real SMS / Email / Push Delivery** | **NOT TESTED** | Development environment uses `DevMockOtpProvider` and mock notification adapter; no real SMS/email/push sent. |

## 4. Regression Test Results
- **Android (`testDebugUnitTest assembleDebug --offline --no-daemon`):** **18 unit tests passed, 0 failures, 0 skipped** across 6 classes (`BUILD SUCCESSFUL`).
- **Backend (`mvn test -B`):** **66 tests run, 0 failures, 0 errors, 0 skipped** (`BUILD SUCCESS`).
- **Web (`npm test -- --run && npm run build`):** **3 test files, 11 tests passed**; `vite build` **succeeded**.

## 5. Screenshots Captured (`artifacts/android-acceptance/`)
- `01_login.png` — Sign In screen
- `02_dashboard.png` — Authenticated Profile & Account dashboard
- `03_contacts.png` — Emergency Contacts list (`1 / 10 active contacts`)
- `04_journey_planning.png` — Journey Planning & MapLibre canvas
- `05_route_alternatives_zero_confidence.png` — Bengaluru route alternatives with `INSUFFICIENT SAFETY DATA` & `Missing:` indicators
- `06_active_journey.png` — Active journey with foreground tracking running
- `07_sos_hold.png` — SOS Evidence Hold placed

## 6. Bugs Found & Remaining Limitations
- **Incremental Gradle hang:** Incremental `:app:mergeDebugResources` stalled when stale `android/app/build` intermediates existed; cleaning `android/app/build` resolved it (`BUILD SUCCESSFUL` in ~14s). No application source code defects were found.
- **Safety Data:** `safety_factor_observations` contains `0` rows, so live route ranking uses the neutral `50.0` safety baseline and travel time/distance only (`confidenceScore = 0.0`).
