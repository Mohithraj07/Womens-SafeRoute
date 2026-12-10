# Security Policy

## Core Principles

- **Privacy-by-Design**: Location data, emergency records, and incident reports are strictly scoped by resource-level authorization. Knowing a UUID never grants access.
- **No Plaintext Secrets**: Passwords use BCrypt (strength 12) or Argon2id; OTPs and refresh tokens are hashed before persistence.
- **No Sensitive Logging**: Passwords, OTPs, JWTs, refresh tokens, and precise GPS coordinates must not be written to application logs.
- **Role Boundaries**: Administrator roles do not grant unrestricted access to live user location tracking.
- **DPDP Act Alignment**: Explicit privacy consent at registration, data export, and account deletion workflows are enforced.
- **CORS & Transport**: CORS origins are environment-configured; production deployments require HTTPS/WSS.
- **Token & Cookie Handling (Phase 1)**: Web refresh tokens use `HttpOnly`, `SameSite=Lax` cookies (`COOKIE_SECURE=true` in production) protected by CSRF header/double-submit validation (`X-XSRF-TOKEN` / `X-Requested-With`); Android tokens are stored in `EncryptedSharedPreferences` backed by Android Keystore `MasterKey`.
- **OTP & Rate Limiting**: `DevMockOtpProvider` is development-only; `OTP_DEV_EXPOSE` defaults to `false` and only exposes OTPs when `APP_ENV=development`. Login, OTP issue/verify, and forgot-password endpoints are rate-limited via Redis.
