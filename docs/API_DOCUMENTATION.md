# API Documentation

Base prefix: `/api/v1`
OpenAPI / Swagger UI (when backend is running): `http://localhost:8080/swagger-ui.html`
OpenAPI JSON spec: `http://localhost:8080/v3/api-docs`

## Implemented Endpoints (Phase 0)

### Health
- `GET /api/v1/health` — Returns service status (`UP`), service name, version, environment, and UTC timestamp wrapped in `ApiResponse<HealthStatusDto>`.
- `GET /actuator/health` — Spring Boot Actuator health endpoint.

## Phase 1 Endpoints (`/api/v1`)

### Authentication (`/auth`)
- `POST /api/v1/auth/register` — Public. Registers a `PENDING_VERIFICATION` user with `USER` role, normalizes email/Indian mobile (`+91XXXXXXXXXX`), hashes password with BCrypt(12), and dispatches a 6-digit OTP via `OtpProvider` (`DevMockOtpProvider` in dev).
- `POST /api/v1/auth/verify-otp` — Public. Verifies single-use 6-digit OTP (`REGISTRATION` or `PASSWORD_RESET`), enforces expiry & attempt limits; activates account on `REGISTRATION`.
- `POST /api/v1/auth/resend-otp` — Public. Resends OTP respecting `OTP_RESEND_COOLDOWN_SECONDS` and rate limits.
- `POST /api/v1/auth/login` — Public. Authenticates via email or Indian mobile + password. Returns short-lived JWT access token (`JWT_ACCESS_EXPIRATION_SECONDS`, default 900s) and sets `HttpOnly` `saferoute_refresh_token` + `XSRF-TOKEN` cookies for `WEB`, or returns `refreshToken` in body for `MOBILE`.
- `POST /api/v1/auth/refresh` — Public (requires valid refresh cookie + CSRF header for `WEB`, or `refreshToken` in body for `MOBILE`). Rotates refresh token and revokes the entire token family if reuse is detected.
- `POST /api/v1/auth/logout` — Revokes current refresh token and clears auth cookies.
- `POST /api/v1/auth/logout-all` — Authenticated (`Bearer` JWT). Revokes all active refresh tokens for the current user.
- `POST /api/v1/auth/forgot-password` — Public. Dispatches `PASSWORD_RESET` OTP without disclosing whether the account exists.
- `POST /api/v1/auth/reset-password` — Public. Verifies `PASSWORD_RESET` OTP, updates password, and revokes all existing sessions.
- `POST /api/v1/auth/change-password` — Authenticated (`Bearer` JWT). Verifies current password, updates password, and revokes all existing sessions.

### Users & Sessions (`/users`)
- `GET /api/v1/users/me` — Authenticated (`USER`, `MODERATOR`, `ADMIN`). Returns `UserProfileDto`.
- `PATCH /api/v1/users/me` — Authenticated. Updates permitted profile fields (`fullName`).
- `GET /api/v1/users/me/sessions` — Authenticated. Lists active non-revoked sessions with device metadata.
- `DELETE /api/v1/users/me/sessions/{sessionId}` — Authenticated. Revokes a specific session owned by the current user.
- `DELETE /api/v1/users/me/sessions/others` — Authenticated. Revokes all other active sessions for the current user.
