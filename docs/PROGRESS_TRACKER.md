# Progress Tracker

Status Legend: `NOT STARTED` | `APPROVED, NOT STARTED` | `IN PROGRESS` | `BLOCKED` | `TESTING` | `COMPLETE`

| Phase | Name | Status | Notes |
| --- | --- | --- | --- |
| Phase 0 | Project Foundation | COMPLETE | Backend & Web builds/tests verified |
| Phase 0.1 | Infrastructure Verification & Corrections | COMPLETE | Docker Postgres+PostGIS, Redis, Flyway, Spring Boot `/api/v1/health`, Web build verified; Android package standardized to `com.saferoute.mobile` |
| Phase 1 | Authentication and Users | COMPLETE | Backend, Web, and Android automated tests + manual verification passed |
| Phase 2 | Emergency Contacts | COMPLETE | Stages 1–9 completed (subject to final E2E verification); Backend 23/23 Maven + Testcontainers, Web 7/7 Vitest + Vite build, Android 13/13 Gradle unit tests + debug APK + live emulator E2E verified; real SMS/email/push NOT IMPLEMENTED |
| Phase 3 | Maps and Routing | NOT STARTED | |
| Phase 4 | Journeys and Tracking | NOT STARTED | |
| Phase 5 | SOS and Emergency Management | NOT STARTED | |
| Phase 6 | Check-ins and Incident Reporting | NOT STARTED | |
| Phase 7 | Facilities and Analytics | NOT STARTED | |
| Phase 8 | Notifications and Admin | NOT STARTED | |
| Phase 9 | Application Integration | NOT STARTED | |
| Phase 10 | Final Testing and Deployment | NOT STARTED | |

---

## Phase 1 Verification Record

### Manual Verification — Android (`com.saferoute.mobile`)
Verified on Android emulator (`emulator-5554`) against the live Spring Boot backend:
- **Registration & OTP**: User registration (`RegisterActivity`), development-mode OTP display (`Development OTP (testing only): XXXXXX`), and single-use OTP verification (`VerifyOtpActivity`) activating the account.
- **Login & Token Storage**: Sign-in (`LoginActivity`) with JWT access token and rotated refresh token stored via Android Keystore-backed `EncryptedTokenStore`.
- **Password Reset & Password Change**: Forgot-password / OTP reset flow (`ForgotPasswordActivity` → `ResetPasswordActivity`) and authenticated password change (`ProfileActivity`).
- **Profile Updates**: Viewing and updating `fullName` (`ProfileActivity` → `PATCH /api/v1/users/me`).
- **Session Persistence & Management**: Listing active sessions with current-session identification (`SessionsActivity` via `X-Refresh-Token`), revoking individual/other sessions, and logout / logout-all.

### Manual Verification — Web (`web/`)
Verified in the React + TypeScript + Vite web application against the live Spring Boot backend:
- **Registration & OTP**: Registration form validation, `PENDING_VERIFICATION` creation, and OTP verification activating the account.
- **Login & Session Persistence**: Sign-in with memory-only access token (`useAuthStore`), `HttpOnly` `SameSite=Lax` refresh cookie, CSRF protection (`X-XSRF-TOKEN` / `X-Requested-With`), and silent refresh on reload.
- **Password Reset & Password Change**: Forgot-password / OTP reset flow and authenticated password change.
- **Profile Updates**: Viewing account/verification status, roles, and updating `fullName`.
- **Session Management**: Viewing active sessions, identifying current session, revoking individual/other sessions, and logout / logout-all.

### Automated Test Results
- **Backend (`cd backend && mvn clean test -B`)**: **14/14 passed** (`0` failures, `0` errors, `0` skipped)
  - `InputNormalizerAndPasswordPolicyTest`: 3/3 passed
  - `OtpServiceTest`: 3/3 passed
  - `RefreshTokenServiceTest`: 2/2 passed
  - `AuthServiceTest`: 2/2 passed
  - `UserServiceTest`: 2/2 passed
  - `HealthControllerTest`: 1/1 passed
  - `AuthIntegrationTest` (Testcontainers `postgis/postgis:16-3.4` + Flyway V1/V2): 1/1 passed
- **Web (`cd web && npm test && npm run build`)**: **4/4 Vitest tests passed** (`auth.test.ts`); TypeScript check and Vite production build (`tsc -b && vite build`) succeeded.
- **Android (`cd android && ./gradlew testDebugUnitTest assembleDebug --no-daemon`)**: **7/7 unit tests passed** (`AuthValidatorTest` 4/4, `TokenRefreshTest` 3/3 with `MockWebServer`); debug APK (`app-debug.apk`) built successfully.

### Remaining Limitations
- **Mock OTP Delivery**: OTP dispatch currently uses `DevMockOtpProvider` (development-only mock adapter) rather than a real external SMS or email gateway. No real SMS or email messages are delivered.
- **Production OTP Setting**: `OTP_DEV_EXPOSE` must remain `false` in production deployments so OTPs are never returned in API responses.

---

## Phase 2 Verification Record (Emergency Contacts)

- **Status**: COMPLETE (Stages 1–9 completed, subject to final end-to-end verification).
- **Database (`V3__emergency_contacts.sql`)**: Added `emergency_contacts`, `contact_verifications`, `contact_invitations`, and `notification_dispatch_logs` with composite FK ownership enforcement (`(contact_id, owner_user_id)`), `uq_emergency_contacts_owner_priority DEFERRABLE INITIALLY DEFERRED`, `DO_NOT_DISTURB` availability check, and max `10` active contacts per user.
- **Backend (`com.saferoute.contacts.*`, `com.saferoute.notifications.*`)**:
  - Contiguous `PRIMARY` → `SECONDARY` priority ordering under `PESSIMISTIC_WRITE` locking.
  - Independent `verification_status` (6-digit OTP, 300s expiry, 5 max attempts, 60s cooldown) and `consent_status` (`PENDING`, `ACCEPTED`, `DECLINED`, `REVOKED`).
  - One-time SOS alerts require `VERIFIED` phone (never suppressed by `DO_NOT_DISTURB` / `UNAVAILABLE`); continuous live-location sharing requires both `VERIFIED` phone and `ACCEPTED` consent (`REVOKED` immediately disables future continuous sharing).
- **Web (`web/src/`)**: `ContactsPage.tsx` (`/contacts`) and `RespondInvitationPage.tsx` (`/contacts/invite/respond`) with informed consent UX.
- **Android (`com.saferoute.mobile`)**: `ContactsActivity`, `AddEditContactActivity`, `ContactDetailActivity`, `RespondInvitationActivity`, `ContactsApi`, `ContactModels`, `ContactValidator`.
- **Automated & Emulator Verification**:
  - Backend (`cd backend && mvn clean test -B`): **23/23 passed** (14 Phase 1 + 9 Phase 2 including `V3MigrationTest` and `ContactIntegrationAndConcurrencyTest`).
  - Web (`cd web && npm test && npm run build`): **7/7 Vitest tests passed** + production build succeeded.
  - Android (`cd android && ./gradlew clean testDebugUnitTest assembleDebug --no-daemon`): **13/13 unit tests passed** + `app-debug.apk` built; live `emulator-5554` E2E verified contact creation, OTP verification, consent acceptance, and consent revocation.
- **Real SMS, Email, and Push Notification Integration**: **NOT IMPLEMENTED** (uses `DEV_MOCK_NOTIFICATION_ADAPTER`; no real messages are delivered).
