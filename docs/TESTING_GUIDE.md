# Testing Guide

## Backend (JUnit 5, Mockito, Testcontainers)

Run unit and WebMvc tests:
```bash
cd backend && mvn clean test
```

Verify live startup and health endpoint against Docker PostgreSQL & Redis:
```bash
set -a && source .env && set +a
cd backend && mvn spring-boot:run
# In another terminal:
curl --noproxy '*' http://localhost:8080/api/v1/health
```

## Web Frontend

Run unit tests and type-check/build:
```bash
cd web && npm test && npm run build
```

## Android

Build debug APK and run unit tests (including `AuthValidatorTest`, `TokenRefreshTest`, `ContactValidatorTest`, and `ContactsApiTest` with `MockWebServer`):
```bash
cd android && ANDROID_HOME=$HOME/Library/Android/sdk ./gradlew clean testDebugUnitTest assembleDebug --no-daemon
```

Install on running emulator (`emulator-5554`):
```bash
~/Library/Android/sdk/platform-tools/adb -s emulator-5554 install -r android/app/build/outputs/apk/debug/app-debug.apk
```
