# Environment Setup

## Prerequisites

- **Java 21** (Temurin JDK 21)
- **Apache Maven 3.9+**
- **Node.js 20+ & npm**
- **Docker & Docker Compose** (with Docker daemon running)
- **Android Studio / Android SDK (API 35) & Gradle** (for building the native Android Java app)

## Configuration

Copy `.env.example` to `.env` at the repository root and customize values if needed. Never commit `.env` or API credentials.

- **PostgreSQL Port**: Docker PostgreSQL defaults to host port `5433` (internal container port `5432`) to avoid conflicting with a local PostgreSQL installation on port `5432`. If another container already occupies `5433` (or `6379` for Redis), override `POSTGRES_PORT`, `DB_URL`, and `REDIS_PORT` in `.env` (e.g., `5434` and `6380`).
- **Docker Internal Networking**: Inside Docker Compose, the `backend` container connects to `postgres:5432` and `redis:6379` using Docker service names.
- **Phase 1 Auth Variables**: Configure `JWT_SECRET` (minimum 32 bytes), `TOKEN_PEPPER`, `JWT_ACCESS_EXPIRATION_SECONDS` (default `900`), `JWT_REFRESH_EXPIRATION_SECONDS` (default `604800`), `COOKIE_SECURE` (`true` in production HTTPS), `OTP_EXPIRY_SECONDS`, `OTP_MAX_ATTEMPTS`, `OTP_RESEND_COOLDOWN_SECONDS`, and `OTP_DEV_EXPOSE` (**MUST be `false` in production**; `true` only for local `APP_ENV=development` testing to display `Development OTP (testing only): XXXXXX` in debug builds). See `.env.example`.
- **Phase 2 Emergency Contacts Variables**: Optional overrides in `application.yml`: `CONTACTS_MAX_PER_USER` (`10`), `CONTACTS_INVITATION_EXPIRY_HOURS` (`72`), `CONTACTS_OTP_EXPIRY_SECONDS` (`300`), `CONTACTS_OTP_MAX_ATTEMPTS` (`5`), `CONTACTS_OTP_RESEND_COOLDOWN_SECONDS` (`60`). Contact OTPs and invitation dispatches use `DEV_MOCK_NOTIFICATION_ADAPTER` (mock only; real SMS/email/push providers are not yet implemented).

## Android Setup & Emulator Connectivity

- **SDK**: Set `ANDROID_HOME` (e.g. `~/Library/Android/sdk` on macOS) or create gitignored `android/local.properties` with `sdk.dir=/Users/<user>/Library/Android/sdk`.
- **Build & Install**:
  ```bash
  cd android
  ./gradlew testDebugUnitTest assembleDebug
  ./gradlew installDebug   # when an emulator or USB device is connected
  ```
- **Emulator-to-Backend Communication**:
  - `android/app/build.gradle` sets `BuildConfig.API_BASE_URL` to `http://10.0.2.2:8080/api/v1/` (Android Emulator alias for host `localhost:8080`).
  - Ensure the Spring Boot backend is running on host port `8080` before launching the app on the emulator.
  - Android sends `clientType: "MOBILE"` on `/auth/login` and `/auth/refresh`, stores JWT access & refresh tokens in `EncryptedSharedPreferences` (`EncryptedTokenStore`), and automatically refreshes expired access tokens on `401` via `ApiClient`'s `TokenRefreshAuthenticator`.
