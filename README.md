# Women's SafeRoute — Intelligent Personal Safety and Emergency Response Network

A full-stack personal safety and emergency response monorepo with:

- **Backend (`backend/`)**: Java 21, Spring Boot 3.4.3, Maven, Spring Security, Spring Data JPA, Hibernate Spatial, PostgreSQL + PostGIS, Redis, Flyway, Spring WebSocket, SpringDoc OpenAPI.
- **Web Frontend (`web/`)**: React, TypeScript, Vite, Tailwind CSS, React Router, Axios, Zustand.
- **Android Frontend (`android/`)**: Native Android Java application with AndroidX, Material Design, Retrofit, OkHttp, Google Play Services Location/Maps, Firebase Cloud Messaging, and foreground tracking service.
- **Infrastructure (`infrastructure/`, `docker-compose.yml`)**: PostgreSQL/PostGIS, Redis, and containerized services.

## Current Status
- **Phase 0 & 0.1**: Project Foundation & Infrastructure Verification — **COMPLETED**
- **Phase 1**: Authentication, Authorization & User Management — **COMPLETE** (Backend 14/14 Maven tests + Testcontainers, Web 4/4 Vitest + Vite build, Android 7/7 Gradle unit tests + debug APK + live emulator E2E verified)
- **Phase 2**: Emergency Contacts — **COMPLETE** (subject to final E2E verification; Backend 23/23 Maven tests + Testcontainers/concurrency, Web 7/7 Vitest + Vite build, Android 13/13 Gradle unit tests + debug APK + live emulator E2E verified; real SMS/email/push NOT IMPLEMENTED)

## Documentation

- [Project Architecture](docs/PROJECT_ARCHITECTURE.md)
- [Development Roadmap](docs/DEVELOPMENT_ROADMAP.md)
- [Database Schema](docs/DATABASE_SCHEMA.md)
- [API Documentation](docs/API_DOCUMENTATION.md)
- [Security Policy](docs/SECURITY_POLICY.md)
- [Environment Setup](docs/ENVIRONMENT_SETUP.md)
- [Testing Guide](docs/TESTING_GUIDE.md)
- [Deployment Guide](docs/DEPLOYMENT_GUIDE.md)
- [Progress Tracker](docs/PROGRESS_TRACKER.md)

## Quick Start (Development)

1. Copy `.env.example` to `.env` and adjust values as needed.
2. Start PostgreSQL (PostGIS) and Redis:
   ```bash
   docker compose up -d postgres redis
   ```
3. Run the backend:
   ```bash
   cd backend && mvn spring-boot:run
   ```
4. Run the web frontend:
   ```bash
   cd web && npm install && npm run dev
   ```
5. Build and run the Android app (emulator connects to host backend via `http://10.0.2.2:8080/api/v1/`):
   ```bash
   cd android && ANDROID_HOME=$HOME/Library/Android/sdk ./gradlew testDebugUnitTest assembleDebug
   ```
