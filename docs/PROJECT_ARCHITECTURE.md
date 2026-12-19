# Project Architecture

## Overview

Women's SafeRoute uses a **modular monolith** architecture in Java 21 / Spring Boot 3.4.3 as the single source of truth for all business logic, safety scoring, emergency workflows, authorization, and data persistence. Both the React web application and the native Android Java application communicate exclusively with the backend over versioned REST APIs (`/api/v1/*`) and authenticated WebSockets.

## Monorepo Layout

```
Womens-SafeRoute/
  backend/          # Java 21 Spring Boot modular monolith
  web/              # React + TypeScript + Vite + Tailwind CSS
  android/          # Native Android Java application (Gradle)
  infrastructure/   # PostgreSQL/PostGIS & Redis configuration
  docs/             # Architecture, schema, API, security, and phase docs
  scripts/          # Development helper scripts
```

## Backend Modules (`com.saferoute.*`)

`common`, `auth`, `users`, `profiles`, `contacts`, `location`, `routing`, `safety`, `journeys`, `sos`, `emergencies`, `checkins`, `incidents`, `facilities`, `notifications`, `community`, `analytics`, `admin`, `audit`.

Each module follows a strict layered package structure:
- `controller/` — REST endpoints and request/response DTO mapping
- `service/` — Business logic and transaction boundaries
- `repository/` — Spring Data JPA / PostGIS spatial queries
- `entity/` — JPA domain entities (never exposed directly via API)
- `dto/` — Immutable Java records / validated request & response DTOs
- `mapper/` — Entity-to-DTO conversion
- `validation/` — Custom domain validators
- `exception/` — Module-specific exceptions handled by `GlobalExceptionHandler`

## Phase 1 Implementation Summary
- **Backend**: `auth` and `users` modules implement JWT access tokens (`15m` default), HMAC-SHA256 hashed refresh-token rotation with token-family reuse revocation, `SecureRandom` 6-digit OTP verification (`DevMockOtpProvider` for dev), Redis-backed rate limiting with in-memory fallback, and `UserController` profile/session endpoints.
- **Web**: React + Zustand (`useAuthStore` memory-only access token, `HttpOnly` refresh cookie via Axios `withCredentials` + silent refresh interceptor) with Register, Verify OTP, Login, Forgot/Reset Password, Dashboard, Profile, and Sessions pages.
- **Android**: Native Java (`com.saferoute.mobile`) with `EncryptedTokenStore` (`EncryptedSharedPreferences` + Android Keystore `MasterKey`), `AuthValidator`, `AuthApi`, and Activities for Login, Register, Verify OTP, Forgot/Reset Password, and Profile/Logout.
