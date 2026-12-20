# 03 — Website Frontend Complete File-by-File Explanation (49 Files)

The React 19 + TypeScript + Vite + Tailwind CSS v4 website lives in `web/`. Notice how the codebase keeps TypeScript types co-located inside `services/`, `store/`, `utils/`, `config/`, and `pages/` rather than a separate `src/types/` folder, and places all HTTP clients in `src/services/`.

---

## 1. Frontend Execution Flow

```text
web/index.html (<div id="root">)
  -> web/src/main.tsx (createRoot + StrictMode + index.css)
    -> web/src/App.tsx
       ├── On mount: initializeWebSession() -> POST /api/v1/auth/refresh (uses HttpOnly cookie)
       ├── Public routes: /, /register, /verify-otp, /login, /forgot-password, /reset-password,
       │                  /contacts/invite/respond, /share/:token
       └── Protected routes (<ProtectedRoute /> checks useAuthStore):
             ├── AppShell (navigation bar + Logout + Call 112)
             └── Page (e.g., JourneyPage)
                   ├── Components (SafeRouteMap)
                   ├── Utils (acquireCurrentLocation, describeSafetyConfidence)
                   └── Services (journeysApi, geocodingApi -> apiClient -> Backend :8080)
```

---

## 2. Root Configs & Build Files (9 files)

| File | Purpose & Key Details |
|---|---|
| `web/index.html` | Root HTML page (`Women's SafeRoute — Intelligent Personal Safety`), defines `<div id="root">` and loads `/src/main.tsx`. |
| `web/package.json` | Defines `dev` (`vite`), `build` (`tsc -b && vite build`), `preview`, `test` (`vitest run`). Key deps: `react` 19, `react-router-dom` 7.4, `zustand` 5.0, `axios` 1.8, `maplibre-gl` 6.21, `lucide-react`. |
| `web/package-lock.json` | Exact npm dependency lockfile for reproducible `npm ci`. |
| `web/tsconfig.json` | Strict TypeScript config (`ES2022`, `react-jsx`, `strict: true`, `noUnusedLocals`, `noUnusedParameters`). |
| `web/tsconfig.tsbuildinfo` | Generated incremental TypeScript build cache (excluded from manual editing). |
| `web/vite.config.ts` | Configures React + Tailwind v4 Vite plugins, excludes `maplibre-gl` from `optimizeDeps`, runs dev server on `:5173`, and proxies `/api` & `/ws` (`ws: true`) to `http://localhost:8080`. |
| `web/Dockerfile` | Multi-stage build: `node:22-alpine` (`npm ci && npm run build`) -> `nginx:1.27-alpine` serving `/usr/share/nginx/html`. |
| `web/nginx.conf` | Serves SPA (`try_files ... /index.html`), `/nginx-health` (200), explicit `application/javascript` MIME for `/assets/*.mjs` (MapLibre web worker), 1-year immutable asset cache, security headers (`nosniff`, `DENY`, `Permissions-Policy: geolocation=(self)`), and proxies `/api/` and `/ws/` (3600s WS timeout) to `http://backend:8080`. |
| `web/.DS_Store` | macOS Finder metadata binary (OS artifact, unused by app). |

---

## 3. Entry, Styling, Config & State (`src/`, `config/`, `store/` — 7 files)

1. **`web/src/vite-env.d.ts`**: Vite ambient TypeScript types (`import.meta.env`).
2. **`web/src/index.css`**: Imports Tailwind CSS v4 (`@import "tailwindcss";`) and defines custom `@theme` palette tokens (`--color-navy-950: #0b132b`, `--color-navy-900: #1c2541`, `--color-navy-800: #283655`, `--color-purple-soft: #7c69ef`, `--color-sos-red: #dc2626`).
3. **`web/src/main.tsx`**: Mounts `<App />` inside `<StrictMode>` onto `#root`.
4. **`web/src/App.tsx`**: Declares `<BrowserRouter>` routes and runs `initializeWebSession()` once on mount so refreshing the browser restores an active session via the `HttpOnly` refresh cookie.
5. **`web/src/config/mapConfig.ts`**: Exports `getTileProviderConfig()`, defaulting to OpenFreeMap (`https://tiles.openfreemap.org/styles/liberty`, OSM ODbL attribution, no-SLA disclaimer) or reading `VITE_MAP_STYLE_URL` / `VITE_TILE_PROVIDER`.
6. **`web/src/store/useAppStore.ts`**: Zustand store tracking `backendStatus` (`'checking' | 'up' | 'unreachable'`) and `healthData`; `checkHealth()` calls `GET /api/v1/health`.
7. **`web/src/store/useAuthStore.ts`**: **In-memory-only** Zustand auth store (`accessToken`, `user`, `isAuthenticated`, `isInitializing`, `setSession`, `setUser`, `clearSession`, `setInitializing`). Tokens are intentionally never stored in `localStorage` to protect against XSS.

---

## 4. Shared Components (`src/components/` — 3 files)

1. **`web/src/components/AppShell.tsx`**: Shared navigation bar (`Dashboard`, `Journeys`, `History`, `SOS`, `Safety`, `Notifications`, `Contacts`, `Profile`, `Sessions`, `Logout`, `Call 112`) and centered `<main>` layout. Logout calls `logoutUser()` (`POST /auth/logout`) and redirects to `/login`.
2. **`web/src/components/ProtectedRoute.tsx`**: Route guard reading `useAuthStore`. Shows `"Verifying session…"` while `isInitializing` is true, redirects to `/login` if unauthenticated, otherwise renders `<Outlet />`.
3. **`web/src/components/SafeRouteMap.tsx`**: Interactive MapLibre GL map rendering:
   - Candidate route GeoJSON polylines (`#dc2626` red for `hazardWarningRequired`, `#4f46e5` indigo for selected, `#94a3b8` slate for alternatives).
   - Markers for origin (emerald), destination (red), and live `currentPosition` (indigo), with `flyTo` centering.
   - Explicit MapLibre worker URL (`maplibre-gl/dist/maplibre-gl-csp-worker.js?url`), tile load error banner, and OSM attribution/SLA footer.

---

## 5. API Clients (`src/services/` — 5 files)

1. **`web/src/services/api.ts`**:
   - Creates `apiClient` (`baseURL = VITE_API_BASE_URL || '/api/v1'`, `timeout: 10000`, `withCredentials: true`, `X-Requested-With: XMLHttpRequest`).
   - **Request Interceptor:** Attaches `Authorization: Bearer <accessToken>` from `useAuthStore` (skipping public auth endpoints) and copies `XSRF-TOKEN` cookie to `X-XSRF-TOKEN` header.
   - **Response Interceptor:** Queues concurrent 401 failures behind a single `POST /auth/refresh` call; updates `useAuthStore` on success or clears session on failure.
   - Exports `extractApiError()`, Auth functions (`registerUser`, `verifyOtpCode`, `resendOtpCode`, `loginUser`, `logoutUser`, `logoutAllDevices`, `forgotPassword`, `resetPassword`, `changePassword`, `initializeWebSession`), User functions (`fetchMyProfile`, `updateMyProfile`, `fetchSessions`, `revokeSession`, `revokeOtherSessions`), and Contacts functions (`listContacts`, `getContact` [unused export], `createContact`, `updateContact`, `deleteContact`, `reorderContactPriorities`, `sendContactVerificationOtp`, `confirmContactVerificationOtp`, `sendContactInvitation`, `revokeContactConsent`, `respondToContactInvitation`).
2. **`web/src/services/geocodingApi.ts`**: `searchPlaces(q, limit)` (`GET /geocoding/search`) and `reverseGeocode(lat, lng)` (`GET /geocoding/reverse`).
3. **`web/src/services/journeysApi.ts`**: Journey lifecycle (`planJourney`, `listJourneys`, `getJourney`, `startJourney`, `completeJourney`, `cancelJourney`, `ingestLocation`, `placeIncidentHold`, `createShare`, `revokeShare`), Recipient auth/WS (`requestRecipientChallenge`, `resendRecipientChallenge`, `activateRecipientSession`, `fetchRecipientSharedJourney`, `issueRecipientWsTicket`, `buildRecipientWebSocketUrl`).
4. **`web/src/services/safetyApi.ts`**: `submitSafetyObservation`, `listMyObservations`, `listAreaObservations`, `listPendingObservations`, `reviewObservation`, `ingestOsmObservations`, `getPbfCoverage`, `listPbfImportRuns`, `ingestPbfObservations`.
5. **`web/src/services/sosApi.ts`**: `activateSos`, `cancelSos`, `resolveSos`, `retrySosDeliveries`, `listSosHistory`, `fetchEmergencyResources`, `listNotificationHistory`.

---

## 6. Utilities (`src/utils/` — 3 files)

1. **`web/src/utils/geolocation.ts`**: `acquireCurrentLocation()` wraps `navigator.geolocation.getCurrentPosition`, enforcing `MAX_ACCEPTABLE_ACCURACY_METERS = 150`, `MAX_READING_AGE_MS = 60_000`, and finite WGS84 bounds. Throws typed `GeolocationAcquisitionError` (`UNSUPPORTED`, `PERMISSION_DENIED`, `POSITION_UNAVAILABLE`, `TIMEOUT`, `POOR_ACCURACY`, `STALE_READING`, `INVALID_COORDS`) and **never fabricates fallback coordinates**.
2. **`web/src/utils/contactValidation.ts`**: `isValidContactPhone()` and `validateContactForm()` checking name, relationship, Indian/E.164 phone, email format, and email requirement when `preferredChannel === 'EMAIL'`.
3. **`web/src/utils/safetyConfidence.ts`**: `describeSafetyConfidence()` maps `confidenceScore` and `missingDataIndicators` to honest UI labels (`UNAVAILABLE`, `LOW`, `MODERATE`, `SUPPORTED`).

---

## 7. Pages (`src/pages/` — 17 files)

| Page | Route | What It Renders & Handles |
|---|---|---|
| `WelcomePage.tsx` | `/` | Public landing page with live `GET /api/v1/health` badge, `tel:112` button, and links to Dashboard/Login/Register. |
| `RegisterPage.tsx` | `/register` | Validates name, `@` email, Indian mobile, strong password, terms checkbox -> `POST /auth/register`, forwards `destination` (and dev OTP notice if returned) to `/verify-otp`. |
| `VerifyOtpPage.tsx` | `/verify-otp` | 6-digit OTP verification + resend -> redirects to `/login`. |
| `LoginPage.tsx` | `/login` | Email/mobile + password login -> `setSession()` -> `/dashboard`. |
| `ForgotPasswordPage.tsx` | `/forgot-password` | Requests password-reset OTP -> `/reset-password`. |
| `ResetPasswordPage.tsx` | `/reset-password` | Submits 6-digit OTP + new password -> `/login`. |
| `DashboardPage.tsx` | `/dashboard` | Authenticated hub with user status, `tel:112`, and 8 module cards. |
| `ProfilePage.tsx` | `/profile` | View/edit `fullName` (`PATCH /users/me`) and change password (`POST /auth/change-password`, clearing session). |
| `SessionsPage.tsx` | `/sessions` | Lists active sessions, revokes single/other sessions, or logs out all devices. |
| `ContactsPage.tsx` | `/contacts` | Manage up to 10 contacts, priority reordering within tier, 60s OTP verification modal, consent invite generation, consent revocation, and delete confirmation. |
| `RespondInvitationPage.tsx` | `/contacts/invite/respond` | Public `?token=` page allowing contacts to `ACCEPT` or `DECLINE` continuous live-sharing consent. |
| `JourneyPage.tsx` | `/journeys` | GPS acquisition / **explicit** place search (never search-as-you-type), `SafeRouteMap`, `foot`/`car` route cards with `describeSafetyConfidence()`, start/complete/cancel/deviation/SOS hold, `watchPosition` streaming (`>=5s`, `<=250m`), and share creation/revocation. |
| `JourneyHistoryPage.tsx` | `/history` | Lists all journeys with status, deviation counts, incident holds, and deep-links to `/journeys?journeyId=...`. |
| `SosPage.tsx` | `/sos` | Activates SOS (optionally attaching fresh GPS), cancels/resolves/retries failed deliveries, shows delivery status (`MOCK_SENT` clearly labeled), and displays Indian helplines (`112/181/1091/108`). |
| `SafetyObservationsPage.tsx` | `/safety` | Submits community observations (`PENDING`), queries area/mine observations; `MODERATOR`/`ADMIN` review queue; `ADMIN` Overpass & Local PBF import controls with 2s polling while `RUNNING`. |
| `NotificationsPage.tsx` | `/notifications` | Read-only audit table of SOS notification deliveries (`GET /notifications/history`). |
| `RecipientSharePage.tsx` | `/share/:token` | Public live-location viewer: requests OTP challenge -> activates recipient JWT -> fetches WS ticket -> connects to `/ws/recipient` (`saferoute.v1`, `ticket.<raw>`), handles `LOCATION_UPDATE`, `HEARTBEAT`, `ACCESS_REVOKED`, `JOURNEY_ENDED`, and exponential backoff reconnects. |

---

## 8. Unit & Service Tests (`src/__tests__/` — 5 files)

- `auth.test.ts`: Tests `validateRegistrationForm`, `validateLoginForm`, `useAuthStore`, `extractApiError`, `initializeWebSession`.
- `contacts.test.ts`: Tests phone/form validation and `apiClient` calls for all `/contacts` endpoints.
- `geolocation.test.ts`: Tests `acquireCurrentLocation` across granted, denied, poor accuracy, stale, timeout, unavailable, invalid coords, and recovery.
- `journeys.test.ts`: Tests `getTileProviderConfig`, `describeSafetyConfidence`, and `applyRecipientWsMessage`.
- `safetyAndSos.test.ts`: Tests all `/safety/observations/*`, `/sos/*`, and `/notifications/history` service calls and error propagation.
