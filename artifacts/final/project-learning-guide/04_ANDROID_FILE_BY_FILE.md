# 04 — Android Application Complete File-by-File Explanation (73 Files)

The native Java Android application lives in `android/` (`com.saferoute.mobile`). It targets **Android SDK 35** (`minSdk 26`, Java 17) and uses **Retrofit + OkHttp**, **AndroidX Security Crypto (`EncryptedSharedPreferences`)**, **Google Play Services Location (`FusedLocationProviderClient`)**, and **MapLibre Native Android**.

---

## 1. Android Application Lifecycle & Navigation

```text
Launcher -> SplashActivity (350 ms)
               ├── EncryptedTokenStore.hasSession() == true  -> ProfileActivity (Authenticated Hub)
               └── EncryptedTokenStore.hasSession() == false -> MainActivity (Landing + Health + 112)
                                                                   └── Sign In -> LoginActivity
```

- **Session Persistence:** `EncryptedTokenStore` stores `access_token` and `refresh_token` inside `EncryptedSharedPreferences` backed by Android Keystore (`AES256_SIV` / `AES256_GCM`). It **never** falls back to plaintext `SharedPreferences`.
- **Automatic Token Refresh:** `ApiClient.TokenRefreshAuthenticator` intercepts HTTP `401` responses, synchronizes concurrent refreshes, calls `POST auth/refresh` with `clientType = "MOBILE"`, saves the rotated tokens, and clears tokens if refresh fails.
- **Background Tracking:** Starting a journey in `JourneyActivity` launches `JourneyTrackingForegroundService` (`foregroundServiceType="location"`), which shows a persistent notification and streams GPS updates every 8 seconds even if the user locks the screen or switches apps. Logging out or revoking location permission stops the service cleanly.

---

## 2. Java Source Files (`app/src/main/java/com/saferoute/mobile/` — 36 files)

### Entry Point (`com.saferoute.mobile` — 1 file)
- **`MainActivity.java`**: Public landing screen (`activity_main.xml`). Calls `HealthApi.getHealth()` (`GET health`) to show backend status, opens the phone dialer for `tel:112` via `Intent.ACTION_DIAL` (no `CALL_PHONE` permission needed), and routes Sign In to `ProfileActivity` or `LoginActivity` based on `EncryptedTokenStore.hasSession()`.

### Authentication & Validation (`auth/` & `contacts/` — 4 files)
- **`auth/SecureTokenStore.java`** (`interface`): Contract (`saveTokens`, `getAccessToken`, `getRefreshToken`, `clearTokens`, `hasSession`).
- **`auth/EncryptedTokenStore.java`**: Implements `SecureTokenStore` using `MasterKey` (`AES256_GCM`) and `EncryptedSharedPreferences` (`saferoute_secure_tokens`); throws `IllegalStateException` on crypto failure rather than degrading to plaintext.
- **`auth/AuthValidator.java`**: Validates registration (`fullName`, `@` email, `^(\+91|91|0)?[6-9]\d{9}$` mobile, `termsAccepted`), password policy (8–128 chars, upper+lower+digit+special), and 6-digit OTPs.
- **`contacts/ContactValidator.java`**: Validates emergency contact names, relationships, Indian/international E.164 phone numbers, optional email (`EMAIL` channel requires email), and 6-digit OTPs.

### Networking & DTOs (`network/` — 12 files)
- **`network/ApiClient.java`**: Builds public and authenticated `Retrofit` singletons (`BuildConfig.API_BASE_URL`, `10.0.2.2:8080/api/v1/` in debug). Injects `Authorization: Bearer <token>` (skipping public auth/invitation paths) and attaches `TokenRefreshAuthenticator` for synchronized 401 refresh.
- **`network/ApiErrorParser.java`**: Parses `ApiEnvelope.message` from error response bodies or formats `fallbackPrefix + " (HTTP " + code + ")"`.
- **`network/HealthApi.java` & `HealthResponse.java`**: `GET health`.
- **`network/AuthApi.java` & `AuthModels.java`**: Retrofit endpoints & DTOs for `/auth/*` (`register`, `verify-otp`, `resend-otp`, `login`, `refresh`, `logout`, `logout-all`, `forgot-password`, `reset-password`, `change-password`) and `/users/me*` (`getProfile`, `updateProfile`, `listSessions`, `revokeSession`, `revokeOtherSessions` using `X-Refresh-Token`).
- **`network/ContactsApi.java` & `ContactModels.java`**: Retrofit endpoints & DTOs for `/contacts*` CRUD, `/priorities`, `/verify/{send,confirm}`, `/invite`, `/consent/revoke`, and public `/invitations/respond`.
- **`network/JourneyApi.java` & `JourneyModels.java`**: Retrofit endpoints & DTOs for `/geocoding/{search,reverse}`, `/journeys` (plan, list, detail, `start`, `complete`, `locations`, `incident-hold`).
- **`network/SosApi.java` & `SosModels.java`**: Retrofit endpoints & DTOs for `/sos/{activate,{id}/cancel,{id}/retry,emergency-resources}` and `GET sos`.

### Background Location Service (`service/` — 1 file)
- **`service/JourneyTrackingForegroundService.java`**: Extends `android.app.Service`.
  - Runs as a foreground location service (`CHANNEL_ID`) streaming GPS updates via `FusedLocationProviderClient` (8s interval, min 5s / 10m) to `POST journeys/{id}/locations`.
  - Buffers failed location ticks in a `ConcurrentLinkedQueue` (`offlineBuffer`) and flushes them when connectivity recovers.
  - Raises a high-priority local notification (`CHANNEL_DEVIATION_ID`) when the backend's `DeviationEvaluationDto` reports `deviationTriggered == true`.
  - Stops itself if `ACCESS_FINE_LOCATION` is revoked, on `SecurityException`, or on HTTP `401`/`403` from the backend.

### UI Activities & Helpers (`ui/` — 18 files)
| File | Layout | Responsibility & Key Behaviour |
|---|---|---|
| `SplashActivity.java` | `activity_splash.xml` | 350 ms splash routing to `ProfileActivity` (if session exists) or `MainActivity`. |
| `LoginActivity.java` | `activity_login.xml` | Calls `POST auth/login` (`clientType = "MOBILE"`), saves JWTs to `EncryptedTokenStore`, navigates to `ProfileActivity`. |
| `RegisterActivity.java` | `activity_register.xml` | Validates via `AuthValidator`, calls `POST auth/register`, forwards `destination` (and `devOtp` in `BuildConfig.DEBUG` only) to `VerifyOtpActivity`. |
| `VerifyOtpActivity.java` | `activity_verify_otp.xml` | Verifies or resends 6-digit OTP; navigates to `LoginActivity`. |
| `ForgotPasswordActivity.java` | `activity_forgot_password.xml` | Requests reset OTP -> navigates to `ResetPasswordActivity`. |
| `ResetPasswordActivity.java` | `activity_reset_password.xml` | Resets password with 6-digit OTP -> navigates to `LoginActivity`. |
| `ProfileActivity.java` | `activity_profile.xml` | Authenticated home hub: profile view/edit, password change, logout / logout-all (stops `JourneyTrackingForegroundService` + clears tokens), and navigation buttons to SOS, Journeys, History, Contacts, Sessions, and Settings. |
| `SessionsActivity.java` | `activity_sessions.xml` | Lists active sessions (`X-Refresh-Token`), revokes single/other sessions, or logs out all devices. |
| `SettingsActivity.java` | `activity_settings.xml` | Shows DPDP 24h GPS retention notice, live `ACCESS_FINE_LOCATION`/`ACCESS_COARSE_LOCATION` status, button to open Android App Settings, and shortcuts to Profile/Contacts/Sessions. |
| `ContactsActivity.java` | `activity_contacts.xml` | Lists up to 10 active contacts + inactive contacts, shows verification/consent/SOS eligibility, and reorders priorities within tier. |
| `AddEditContactActivity.java` | `activity_add_edit_contact.xml` | Create/edit contact form (`PRIMARY`/`SECONDARY`, `SMS`/`EMAIL`/`PUSH`/`ALL`, availability, notification flags) validated by `ContactValidator`. |
| `ContactDetailActivity.java` | `activity_contact_detail.xml` | Send/confirm phone OTP (60s `CountDownTimer`), send/open consent invite, revoke consent, toggle active, edit, or delete contact. |
| `RespondInvitationActivity.java` | `activity_respond_invitation.xml` | Public screen to accept or decline a contact live-sharing consent token. |
| `JourneyActivity.java` | `activity_journey.xml` | MapLibre (`openfreemap`) planner & tracker: requests `ACCESS_FINE_LOCATION` & `POST_NOTIFICATIONS`, handles permanent denial with Settings dialog, gets current GPS via `LocationValidationHelper`, searches places, plans routes, draws GeoJSON `LineLayer`, displays `SafetyConfidenceHelper` warnings, starts/completes journeys, launches `JourneyTrackingForegroundService`, and places SOS evidence holds. |
| `JourneyHistoryActivity.java` | `activity_journey_history.xml` | Lists journeys with status, deviation counts, and incident hold flags; links back to `JourneyActivity`. |
| `SosActivity.java` | `activity_sos.xml` | Attaches validated GPS if permission granted (never fabricates coords if denied), calls `POST sos/activate`, shows Indian helplines (`112/181/1091/108` with `ACTION_DIAL`), and supports cancel & retry for `FAILED`/`UNKNOWN` deliveries. |
| `LocationValidationHelper.java` | *(Helper)* | Pure Java validator: WGS84 coordinate bounds, staleness `<= 60s`, accuracy `> 0m && <= 150m`. |
| `SafetyConfidenceHelper.java` | *(Helper)* | Pure Java helper turning `confidenceScore`, `missingDataIndicators`, and `safetyDisclaimer` into clear, non-misleading text. |

*(Note: Android does not currently implement a dedicated Safety Observations moderation UI or Recipient Share viewer—those live on the Website.)*

---

## 3. Manifest, XML Resources & Gradle Configs (29 files)

- **`AndroidManifest.xml`**: Requests `INTERNET`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION`, `POST_NOTIFICATIONS`. Sets `allowBackup="false"`, `usesCleartextTraffic="${usesCleartextTraffic}"` (true only in debug for `10.0.2.2`), registers `SplashActivity` as launcher (`exported="true"`), 15 non-exported Activities, and `JourneyTrackingForegroundService` (`foregroundServiceType="location"`).
- **`res/values/{colors,strings,themes}.xml`**: Material3 light theme (`Theme.WomensSafeRoute`) using `navy_950`, `navy_900`, `purple_soft`, and `sos_red`.
- **`res/layout/activity_*.xml` (17 files)**: XML UI layouts bound via `findViewById` in each corresponding Activity.
- **Gradle (`build.gradle`, `settings.gradle`, `gradle.properties`, `app/build.gradle`, `app/proguard-rules.pro`, `gradle-wrapper.*`):** Configures AGP `8.7.3`, Gradle `8.10.2`, `minSdk 26`, `targetSdk 35`, Java 17, `API_BASE_URL` (`http://10.0.2.2:8080/api/v1/` debug vs HTTPS release), ProGuard keep rules for Retrofit/Gson DTOs, and `firebase-messaging:24.1.0` dependency (declared for future FCM client integration).

---

## 4. Android Unit Tests (`app/src/test/java/com/saferoute/mobile/` — 8 files)
- `AuthValidatorTest.java`, `ContactValidatorTest.java`, `LocationValidationHelperTest.java`, `SafetyConfidenceHelperTest.java` (pure JVM unit tests).
- `ContactsApiTest.java`, `JourneyIntegrationTest.java`, `SosApiTest.java`, `TokenRefreshTest.java` (`OkHttp MockWebServer` tests verifying Retrofit contracts, 401 single-flight refresh, public endpoint header omission, and error parsing).
